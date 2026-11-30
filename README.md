# Arquitetura — Comparador de Preços de Livros

Base: `docs/superpowers/specs/2026-11-30-comparador-livros-design.md` (aprovado).
Este documento escolhe as ferramentas e define a organização do código, o que o
design deixou em aberto (seção 8). As escolhas aqui são **propostas do Claude**
e podem ser revistas.

> **Sobre versões:** este documento não fixa números de versão. Na criação do
> projeto, usar as versões estáveis atuais (Kotlin, Spring Boot, AGP, Compose
> BOM) e fixá-las no `libs.versions.toml`.

---

## 1. Visão geral

```mermaid
flowchart LR
    subgraph Android["App Android (Kotlin + Compose)"]
        UI[Telas Compose] --> VM[ViewModels]
        VM --> Repo[BookRepository]
        Repo --> Api[Retrofit client]
        Repo --> Local[(DataStore<br/>buscas recentes)]
    end

    Api -- HTTPS/JSON --> BE

    subgraph BE["Backend (Kotlin + Spring Boot WebFlux)"]
        C[Controllers] --> UC[Casos de uso]
        UC --> Cache[(Caffeine cache)]
        UC --> P1[[BookCatalog]]
        UC --> P2[[PriceSource ×N]]
        UC --> P3[[BookAiService]]
    end

    P1 --> GB[Google Books API]
    P2 --> ML[Mercado Livre API<br/>ou modo demo]
    P2 --> SC[Livraria X<br/>raspagem]
    P3 --> GM[Gemini API<br/>plano gratuito]
```

O app só conhece o backend. O backend só conhece as **interfaces** (portas). As
integrações concretas são adaptadores que podem ser trocados.

---

## 2. Estrutura do repositório (monorepo)

```
comparador-livros/
├── backend/                 # Spring Boot (Gradle Kotlin DSL)
├── android/                 # App Android (Gradle Kotlin DSL)
├── docs/
│   ├── superpowers/specs/   # design aprovado
│   ├── architecture.md      # este arquivo
│   └── adr/                 # decisões registradas (1 arquivo por decisão)
├── .github/workflows/       # CI: build + testes de backend e android
└── README.md
```

Usar um monorepo facilita a vida de quem avalia o portfólio: um link só, e o
histórico mostra a evolução das duas pontas juntas. O backend e o app são
builds Gradle independentes, cada um com o próprio `settings.gradle.kts`.

---

## 3. Backend

### 3.1 Stack

| Preocupação | Escolha | Motivo |
|---|---|---|
| Framework | Spring Boot + **WebFlux** + **Coroutines** | Consultar várias fontes em paralelo, com `async/await` e timeout por fonte, fica natural |
| HTTP de saída | `WebClient` | Já vem com o WebFlux. Gemini, Google Books e ML são chamados por REST puro, sem SDK |
| Raspagem | **Jsoup** | Faz o parse de HTML. A requisição em si vai pelo `WebClient`, com User-Agent e limite |
| Cache | **Caffeine** (em memória) | Não precisa de infraestrutura extra no plano gratuito |
| Rate limit | **Bucket4j** (filtro por IP) | Protege a cota gratuita |
| Serialização | Jackson + módulo Kotlin | É o padrão do Spring |
| Validação da saída da IA | DTOs Kotlin + validação manual | Se não validar, cai no fallback |
| Documentação da API | **springdoc-openapi** | Gera um Swagger UI, que ajuda no portfólio e funciona como contrato com o app |
| Testes | JUnit 5, **MockK**, **WireMock** (respostas gravadas), `WebTestClient` | Testes sem rede |
| Config/segredos | `application.yml` + variáveis de ambiente | Nenhuma chave no repositório |

### 3.2 Camadas (hexagonal leve)

```
backend/src/main/kotlin/br/dev/christian/livros/
├── domain/                      # Kotlin puro, sem Spring
│   ├── model/                   # Book, Edition, Offer, OfferMatch, SourceStatus
│   └── port/                    # interfaces (portas)
│       ├── BookCatalog.kt       # buscar edições, obter edição por volumeId
│       ├── PriceSource.kt       # buscar ofertas de uma edição
│       └── BookAiService.kt     # normalizar consulta, classificar anúncios
├── application/                 # casos de uso (regras do produto)
│   ├── SearchEditionsUseCase.kt
│   ├── FindOffersUseCase.kt
│   └── matching/                # heurística de fallback (ISBN, título/autor)
├── adapter/
│   ├── inbound/web/             # controllers, DTOs de resposta, error handler
│   └── outbound/
│       ├── googlebooks/         # BookCatalog
│       ├── mercadolivre/        # PriceSource (real + modo demo)
│       ├── scraping/            # PriceSource por livraria
│       └── gemini/              # BookAiService (+ NoOpAiService)
└── config/                      # beans, cache, rate limit, WebClient, props
```

**Regra:** `domain` não importa nada de `application` nem de `adapter`, e
`application` não importa nada de `adapter`. Um teste com **ArchUnit** garante
isso, o que também ajuda a mostrar a arquitetura para quem avalia.

### 3.3 Portas (contratos internos)

```kotlin
interface BookCatalog {
    suspend fun search(query: NormalizedQuery): List<Edition>
    suspend fun getEdition(volumeId: String): Edition?
}

interface PriceSource {
    val id: String                       // "mercadolivre", "livraria-x"
    suspend fun findOffers(edition: Edition): List<RawOffer>
}

interface BookAiService {
    suspend fun normalize(userText: String): NormalizedQuery?          // null = falhou
    suspend fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch>?
}

enum class OfferMatch { MESMA_EDICAO, INCERTO, OUTRA_EDICAO, NAO_E_LIVRO }
```

Um retorno `null` da IA significa "use o fallback". Os casos de uso nunca
lançam exceção por causa da IA.

### 3.4 Fluxo: buscar ofertas

```mermaid
sequenceDiagram
    participant App
    participant API as OffersController
    participant UC as FindOffersUseCase
    participant Cat as BookCatalog
    participant Src as PriceSource (×N, paralelo)
    participant AI as BookAiService
    participant H as Heurística

    App->>API: GET /api/books/{volumeId}/offers
    API->>UC: execute(volumeId)
    UC->>UC: cache hit? → retorna
    UC->>Cat: getEdition(volumeId)
    par cada fonte, timeout 5s
        UC->>Src: findOffers(edition)
    end
    UC->>UC: filtra só "novo", descarta preço inválido
    UC->>AI: classify(edition, offers)
    alt IA ok
        AI-->>UC: mapa de OfferMatch
    else IA falhou / cota / JSON inválido
        UC->>H: classify(edition, offers)
    end
    UC->>UC: separa confirmadas × incertas, ordena por preço, guarda no cache
    UC-->>API: OffersResult(confirmed, uncertain, sourceStatus[])
    API-->>App: 200 JSON
```

Se uma fonte falha ou estoura o timeout, ela aparece como `FAILED` ou
`TIMEOUT` em `sourceStatus`, e as outras seguem normalmente.

### 3.5 Contrato HTTP (v1)

```
GET /api/books/search?q={texto}
200 → {
  "editions": [
    { "volumeId": "...", "title": "...", "authors": ["..."],
      "publisher": "...", "year": 2015, "isbn13": "978...", "language": "pt",
      "thumbnailUrl": "https://..." }
  ],
  "aiUsed": true
}

GET /api/books/{volumeId}/offers
200 → {
  "edition": { ...mesma forma acima... },
  "confirmed": [ Offer ],
  "uncertain": [ Offer ],
  "sources":   [ { "id": "mercadolivre", "status": "OK|FAILED|TIMEOUT|DEMO" } ]
}

Offer = { "store": "Mercado Livre", "title": "...", "price": 39.90,
          "currency": "BRL", "url": "https://...", "freeShipping": true }

Erros: 400 (q vazio), 404 (volumeId desconhecido), 429 (rate limit),
       503 (nenhuma fonte respondeu) — corpo { "code": "...", "message": "..." }
```

O `price` vai como número decimal no JSON e vira `BigDecimal` no backend.
Nunca usar `Double` para dinheiro.

### 3.6 Cache

| Chave | Conteúdo | Validade |
|---|---|---|
| `search:{q normalizado}` | lista de edições | 24 h |
| `edition:{volumeId}` | edição | 24 h |
| `ai:normalize:{q}` | consulta normalizada | 7 dias |
| `offers:{volumeId}` | resultado final | 30 min |

### 3.7 Mercado Livre: real × demo

`MercadoLivrePriceSource` tem dois modos, escolhidos por config
(`livros.sources.mercadolivre.mode=live|demo`):
- **live:** usa o token de aplicação (client credentials) e renova o token
  automaticamente.
- **demo:** lê as respostas reais da API gravadas em
  `src/main/resources/demo/mercadolivre/*.json`. Nesse modo, `sourceStatus`
  devolve `DEMO`, e o app mostra a etiqueta "dados de demonstração".

As mesmas gravações servem de fixture para o WireMock nos testes.

### 3.8 Gemini

- Chamada REST com `responseMimeType: application/json` e schema de resposta.
- O prompt fica versionado em `resources/prompts/*.txt`, e não espalhado pelo
  código.
- Timeout curto (ex.: 4 s). Um erro 429 do Gemini ativa o fallback e marca
  `aiUsed=false`.
- O `NoOpAiService` (sempre devolve `null`) entra quando não existe uma chave
  configurada. O projeto roda localmente sem nenhuma chave.

---

## 4. App Android

### 4.1 Stack

| Preocupação | Escolha |
|---|---|
| UI | **Jetpack Compose** + Material 3 |
| Arquitetura | **MVVM com estado unidirecional** (`UiState` imutável via `StateFlow`) |
| Navegação | Navigation Compose (3 destinos) |
| DI | **Hilt** |
| Rede | Retrofit + OkHttp + kotlinx.serialization |
| Imagens | Coil |
| Persistência local | DataStore (buscas recentes, máx. 10) |
| Testes | JUnit, MockK, Turbine (Flows), testes de UI Compose nas telas principais |

### 4.2 Pacotes (módulo único, organizado por feature)

```
android/app/src/main/java/br/dev/christian/livros/
├── core/
│   ├── network/        # Retrofit, DTOs, mapeamento de erro → domínio
│   ├── data/           # BookRepository, RecentSearchesStore
│   ├── model/          # Edition, Offer, OffersResult (modelos do app)
│   └── ui/             # tema, componentes comuns (Loading, Error, Empty)
├── feature/
│   ├── search/         # SearchScreen + SearchViewModel
│   ├── editions/       # EditionsScreen + EditionsViewModel
│   └── offers/         # OffersScreen + OffersViewModel
└── MainActivity.kt / NavGraph.kt
```

Um módulo único basta para 3 telas. Dividir em módulos Gradle seria
superdimensionar o projeto, e isso pode pesar contra numa avaliação.

### 4.3 Estado das telas

```kotlin
sealed interface OffersUiState {
    data object Loading : OffersUiState
    data class Success(
        val edition: Edition,
        val confirmed: List<Offer>,
        val uncertain: List<Offer>,
        val failedSources: List<String>,   // aviso discreto de resultado parcial
        val isDemo: Boolean
    ) : OffersUiState
    data object Empty : OffersUiState
    data class Error(val message: String) : OffersUiState
}
```

Se a busca de edições devolver exatamente uma candidata forte, o app vai
direto para as Ofertas.

### 4.4 Configuração

A URL do backend vem por `BuildConfig`, com flavors `local` (emulador →
`10.0.2.2`) e `prod` (demo hospedada). O app não guarda nenhuma chave.

---

## 5. Transversal

- **CI (GitHub Actions):** um workflow para o backend (build, testes e
  ArchUnit) e outro para o app (build, testes unitários e lint). Cada um só
  roda quando a pasta dele muda.
- **Logs:** um log estruturado por requisição, com tempo e status por fonte,
  além do uso da IA. Não registrar a chave nem o token.
- **ADRs** em `docs/adr/`: 0001 Kotlin + monorepo, 0002 WebFlux + coroutines,
  0003 IA com fallback obrigatório, 0004 modo demo do ML. São curtos e mostram
  o raciocínio por trás das escolhas para quem avalia.
- **Rodar local:** `./gradlew bootRun` no backend, que funciona sem nenhuma
  chave (IA desligada e ML em modo demo), e o app no emulador com o flavor
  `local`.

---

## 6. Ordem sugerida de construção

1. **Teste do token do ML.** Decide `live` ou `demo` (risco nº 1 do design).
2. Backend: o domínio, as portas e os casos de uso, com fakes e testes.
3. Os adaptadores Google Books e Mercado Livre, testados com WireMock.
4. O adaptador Gemini, junto com a heurística de fallback.
5. Um adaptador de raspagem (1 livraria, depois de checar `robots.txt`).
6. App: o tema e as 3 telas consumindo o backend local.
7. CI, README com diagramas, ADRs, hospedagem da demo e o APK nas Releases.

## 7. Ainda em aberto (decidir durante a construção)

- Qual livraria raspar (depende do `robots.txt` e dos termos de uso).
- O provedor de hospedagem gratuita do backend. ⚠️ Os planos gratuitos mudam
  com frequência, então isso deve ser verificado na hora.
- O modelo exato do Gemini no plano gratuito, escolhido no console do AI
  Studio.