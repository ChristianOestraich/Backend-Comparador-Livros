package com.project.backendcomparadorlivros.adapter.inbound.web

import org.junit.jupiter.api.Test
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

class RateLimitFilterTest {

    @RestController
    class PingController {
        @GetMapping("/api/ping")
        fun ping() = "ok"

        @GetMapping("/actuator/health")
        fun health() = "UP"
    }

    private var now = 0L

    private val client = WebTestClient.bindToController(PingController())
        .webFilter<WebTestClient.ControllerSpec>(RateLimitFilter(perMinute = 30, clock = { now }))
        .build()

    private fun get(path: String, ip: String) =
        client.get().uri(path).header("X-Forwarded-For", ip).exchange()

    @Test
    fun `a 31a requisicao no mesmo minuto da 429`() {
        repeat(30) { get("/api/ping", "1.1.1.1").expectStatus().isOk }
        get("/api/ping", "1.1.1.1")
            .expectStatus().isEqualTo(429)
            .expectBody().jsonPath("$.code").isEqualTo("RATE_LIMITED")
    }

    @Test
    fun `outro ip nao e afetado`() {
        repeat(31) { get("/api/ping", "1.1.1.1") }
        get("/api/ping", "2.2.2.2").expectStatus().isOk
    }

    @Test
    fun `minuto seguinte libera de novo`() {
        repeat(31) { get("/api/ping", "1.1.1.1") }
        now += 60_000
        get("/api/ping", "1.1.1.1").expectStatus().isOk
    }

    @Test
    fun `health nao e limitado`() {
        repeat(40) { get("/actuator/health", "1.1.1.1").expectStatus().isOk }
    }

    @Test
    fun `usa o primeiro ip do X-Forwarded-For`() {
        repeat(30) { get("/api/ping", "3.3.3.3, 10.0.0.1") }
        get("/api/ping", "3.3.3.3, 10.0.0.2").expectStatus().isEqualTo(429)
    }
}