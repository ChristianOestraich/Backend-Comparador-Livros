package com.project.backendcomparadorlivros.adapter.outbound.googlebooks

import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import kotlinx.coroutines.test.runTest
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.ExchangeFunction
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleBooksCatalogTest {

    private val requests = mutableListOf<ClientRequest>()

    private fun fixture(name: String) =
        javaClass.getResource("/fixtures/googlebooks/$name")!!.readText()

    /** WebClient que não vai à rede: responde com o status/corpo dados e guarda a requisição. */
    private fun catalog(status: HttpStatus = HttpStatus.OK, body: String = "", apiKey: String? = null) =
        GoogleBooksCatalog(
            WebClient.builder()
                .baseUrl("https://www.googleapis.com/books/v1")
                .exchangeFunction(ExchangeFunction { request ->
                    requests += request
                    Mono.just(
                        ClientResponse.create(status)
                            .header("Content-Type", "application/json")
                            .body(body)
                            .build(),
                    )
                })
                .build(),
            apiKey = apiKey,
        )

    @Test
    fun `mapeia os campos de um volume completo`() = runTest {
        val e = catalog(body = fixture("search-sample.json")).search(NormalizedQuery("Sapiens", null)).first()
        assertEquals("vol-completo", e.volumeId)
        assertEquals("Sapiens", e.title)
        assertEquals(listOf("Yuval Noah Harari"), e.authors)
        assertEquals("L&PM", e.publisher)
        assertEquals(2015, e.year)
        assertEquals("9788525432186", e.isbn13)
        assertEquals("pt", e.language)
    }

    @Test
    fun `thumbnail vira https`() = runTest {
        val e = catalog(body = fixture("search-sample.json")).search(NormalizedQuery("Sapiens", null)).first()
        assertEquals("https://books.google.com/books/content?id=vol-completo&zoom=1", e.thumbnailUrl)
    }

    @Test
    fun `volume sem ISBN_13 fica com isbn nulo e ano so com 4 digitos funciona`() = runTest {
        val e = catalog(body = fixture("search-sample.json")).search(NormalizedQuery("Sapiens", null))
            .first { it.volumeId == "vol-sem-isbn" }
        assertNull(e.isbn13)
        assertNull(e.thumbnailUrl)
        assertEquals(2020, e.year)
    }

    @Test
    fun `volume sem titulo e descartado`() = runTest {
        val ids = catalog(body = fixture("search-sample.json")).search(NormalizedQuery("Sapiens", null)).map { it.volumeId }
        assertEquals(listOf("vol-completo", "vol-sem-isbn"), ids)
    }

    @Test
    fun `resposta sem items vira lista vazia`() = runTest {
        assertTrue(catalog(body = fixture("empty.json")).search(NormalizedQuery("xyz", null)).isEmpty())
    }

    @Test
    fun `monta a query com intitle, inauthor, printType e maxResults`() = runTest {
        catalog(body = fixture("empty.json")).search(NormalizedQuery("Sapiens", "Harari"))
        val url = requests.single().url()
        assertEquals("/books/v1/volumes", url.path)
        assertTrue(url.query.contains("q=intitle:Sapiens inauthor:Harari"), url.query)
        assertTrue(url.query.contains("printType=books"), url.query)
        assertTrue(url.query.contains("maxResults=20"), url.query)
    }

    @Test
    fun `acentos sao codificados em UTF-8 na url`() = runTest {
        catalog(body = fixture("empty.json")).search(NormalizedQuery("Memórias Póstumas de Brás Cubas", null))
        val url = requests.single().url()
        assertTrue(url.query.contains("intitle:Memórias Póstumas de Brás Cubas"), url.query)
        assertTrue(url.rawQuery.contains("Mem%C3%B3rias"), url.rawQuery)
    }

    @Test
    fun `getEdition mapeia um volume`() = runTest {
        val volume = """{"id":"vol-x","volumeInfo":{"title":"Dom Casmurro","authors":["Machado de Assis"],"language":"pt"}}"""
        val e = catalog(body = volume).getEdition("vol-x")!!
        assertEquals("Dom Casmurro", e.title)
        assertEquals("/books/v1/volumes/vol-x", requests.single().url().path)
    }

    @Test
    fun `getEdition com 404 devolve null`() = runTest {
        assertNull(catalog(status = HttpStatus.NOT_FOUND).getEdition("nao-existe"))
    }

    @Test
    fun `envia a key na busca e no getEdition quando configurada`() = runTest {
        val c = catalog(body = fixture("empty.json"), apiKey = "minha-chave")
        c.search(NormalizedQuery("Sapiens", null))
        assertTrue(requests.last().url().query.contains("key=minha-chave"))
        catalog(status = HttpStatus.NOT_FOUND, apiKey = "minha-chave").getEdition("vol-x")
        assertTrue(requests.last().url().query.contains("key=minha-chave"))
    }

    @Test
    fun `sem key configurada nao envia o parametro`() = runTest {
        catalog(body = fixture("empty.json"), apiKey = "  ").search(NormalizedQuery("Sapiens", null))
        assertTrue(!requests.single().url().query.contains("key="))
    }
}