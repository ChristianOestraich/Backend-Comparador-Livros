package com.project.backendcomparadorlivros.adapter.inbound.web

import com.project.backendcomparadorlivros.application.FindOffersUseCase
import com.project.backendcomparadorlivros.application.HeuristicMatcher
import com.project.backendcomparadorlivros.application.SearchEditionsUseCase
import com.project.backendcomparadorlivros.domain.port.PriceSource
import com.project.backendcomparadorlivros.support.FakeAi
import com.project.backendcomparadorlivros.support.FakeCatalog
import com.project.backendcomparadorlivros.support.FakeSource
import com.project.backendcomparadorlivros.support.SAPIENS
import com.project.backendcomparadorlivros.support.newCache
import com.project.backendcomparadorlivros.support.offer
import org.junit.jupiter.api.Test
import org.springframework.test.web.reactive.server.WebTestClient
import kotlin.test.assertEquals

class BooksControllerTest {

    private val catalog = FakeCatalog(searchResult = listOf(SAPIENS), byId = mapOf(SAPIENS.volumeId to SAPIENS))

    private fun client(sources: List<PriceSource> = listOf(FakeSource ("a") { listOf(offer("Sapiens Harari L&PM", "39.90", url = "https://a/1")) })): WebTestClient {
        val controller = BooksController(
            SearchEditionsUseCase(catalog, FakeAi(), newCache()),
            FindOffersUseCase(catalog, sources, FakeAi(), HeuristicMatcher(), newCache()),
        )
        return WebTestClient.bindToController(controller).controllerAdvice(ErrorHandler()).build()
    }

    @Test
    fun `search devolve edicoes e aiUsed`() {
        client().get().uri("/api/books/search?q=sapiens").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.editions[0].volumeId").isEqualTo("v-sapiens")
            .jsonPath("$.editions[0].isbn13").isEqualTo("9788525432186")
            .jsonPath("$.aiUsed").isEqualTo(false)
    }

    @Test
    fun `q so com espacos da 400 sem chamar o catalogo`() {
        client().get().uri("/api/books/search?q={q}", "   ").exchange()
            .expectStatus().isBadRequest
            .expectBody().jsonPath("$.code").isEqualTo("INVALID_QUERY")
        assertEquals(0, catalog.searchCalls)
    }

    @Test
    fun `q ausente da 400`() {
        client().get().uri("/api/books/search").exchange().expectStatus().isBadRequest
    }

    @Test
    fun `q com 201 caracteres da 400`() {
        client().get().uri("/api/books/search?q={q}", "a".repeat(201)).exchange()
            .expectStatus().isBadRequest
            .expectBody().jsonPath("$.code").isEqualTo("INVALID_QUERY")
    }

    @Test
    fun `offers devolve confirmed, uncertain e sources com preco numerico`() {
        client().get().uri("/api/books/v-sapiens/offers").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.edition.title").isEqualTo("Sapiens")
            .jsonPath("$.confirmed[0].price").isEqualTo(39.9)
            .jsonPath("$.confirmed[0].currency").isEqualTo("BRL")
            .jsonPath("$.uncertain").isEmpty
            .jsonPath("$.sources[0].id").isEqualTo("a")
            .jsonPath("$.sources[0].status").isEqualTo("OK")
    }

    @Test
    fun `edicao desconhecida da 404`() {
        client().get().uri("/api/books/nao-existe/offers").exchange()
            .expectStatus().isNotFound
            .expectBody().jsonPath("$.code").isEqualTo("EDITION_NOT_FOUND")
    }

    @Test
    fun `nenhuma fonte responde da 503`() {
        client(listOf(FakeSource("x") { error("boom") })).get().uri("/api/books/v-sapiens/offers").exchange()
            .expectStatus().isEqualTo(503)
            .expectBody().jsonPath("$.code").isEqualTo("NO_SOURCE_AVAILABLE")
    }
}