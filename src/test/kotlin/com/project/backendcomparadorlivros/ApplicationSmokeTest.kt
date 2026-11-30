package com.project.backendcomparadorlivros

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.env.Environment
import org.springframework.test.web.reactive.server.WebTestClient

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApplicationSmokeTest {

    @Autowired
    lateinit var env: Environment

    private fun client(): WebTestClient {
        val port = env.getProperty("local.server.port")
        return WebTestClient.bindToServer().baseUrl("http://localhost:$port").build()
    }

    @Test
    fun `sobe sem nenhuma chave e o health responde UP`() {
        client().get().uri("/actuator/health").exchange()
            .expectStatus().isOk
            .expectBody().jsonPath("$.status").isEqualTo("UP")
    }

    @Test
    fun `busca responde 200 mesmo sem catalogo configurado`() {
        client().get().uri("/api/books/search?q=sapiens").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.editions").isArray
            .jsonPath("$.aiUsed").isEqualTo(false)
    }
}