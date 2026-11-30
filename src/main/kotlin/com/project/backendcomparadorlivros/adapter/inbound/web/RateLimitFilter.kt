package com.project.backendcomparadorlivros.adapter.inbound.web

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class RateLimitFilter(
    private val perMinute: Int = 30,
    private val clock: () -> Long = System::currentTimeMillis,
) : WebFilter {

    private class Window(val minute: Long, val count: AtomicInteger)

    private val windows: Cache<String, Window> =
        Caffeine.newBuilder().expireAfterAccess(Duration.ofMinutes(10)).build()

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        if (!exchange.request.path.value().startsWith("/api/")) return chain.filter(exchange)

        val minute = clock() / 60_000
        val window = windows.asMap().compute(clientIp(exchange.request)) { _, current ->
            if (current == null || current.minute != minute) Window(minute, AtomicInteger(0)) else current
        }!!
        if (window.count.incrementAndGet() > perMinute) return reject(exchange)
        return chain.filter(exchange)
    }

    private fun clientIp(request: ServerHttpRequest): String =
        request.headers.getFirst("X-Forwarded-For")?.split(",")?.first()?.trim()?.takeIf { it.isNotEmpty() }
            ?: request.remoteAddress?.address?.hostAddress
            ?: "unknown"

    private fun reject(exchange: ServerWebExchange): Mono<Void> {
        val response = exchange.response
        response.statusCode = HttpStatus.TOO_MANY_REQUESTS
        response.headers.contentType = MediaType.APPLICATION_JSON
        val body = """{"code":"RATE_LIMITED","message":"Muitas requisições. Tente de novo em instantes."}"""
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.toByteArray(Charsets.UTF_8))))
    }
}