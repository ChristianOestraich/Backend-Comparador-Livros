package com.project.backendcomparadorlivros.config

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.project.backendcomparadorlivros.adapter.inbound.web.RateLimitFilter
import com.project.backendcomparadorlivros.adapter.outbound.gemini.NoOpAiService
import com.project.backendcomparadorlivros.adapter.outbound.googlebooks.GoogleBooksCatalog
import com.project.backendcomparadorlivros.application.FindOffersUseCase
import com.project.backendcomparadorlivros.application.HeuristicMatcher
import com.project.backendcomparadorlivros.application.SearchEditionsUseCase
import com.project.backendcomparadorlivros.application.SearchResult
import com.project.backendcomparadorlivros.domain.model.OffersResult
import com.project.backendcomparadorlivros.domain.port.BookAiService
import com.project.backendcomparadorlivros.domain.port.BookCatalog
import com.project.backendcomparadorlivros.domain.port.PriceSource
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration

@Configuration
class AppConfig {

    @Bean
    fun heuristicMatcher() = HeuristicMatcher()

    // TEMPORÁRIO: substituído pelo GeminiAiService (quando houver chave) na Tarefa 10.
    @Bean
    fun bookAiService(): BookAiService = NoOpAiService()

    @Bean
    fun bookCatalog(
        @Value("\${livros.googlebooks.base-url:https://www.googleapis.com/books/v1}") baseUrl: String,
        @Value("\${GOOGLE_BOOKS_API_KEY:}") apiKey: String,
    ): BookCatalog = GoogleBooksCatalog(WebClient.builder().baseUrl(baseUrl).build(), apiKey = apiKey)

    @Bean
    fun searchEditionsUseCase(catalog: BookCatalog, ai: BookAiService) =
        SearchEditionsUseCase(catalog, ai, cache<SearchResult>(Duration.ofHours(24)))

    @Bean
    fun findOffersUseCase(
        catalog: BookCatalog,
        sources: ObjectProvider<PriceSource>,
        ai: BookAiService,
        matcher: HeuristicMatcher,
    ) = FindOffersUseCase(
        catalog = catalog,
        sources = sources.orderedStream().toList(),
        ai = ai,
        matcher = matcher,
        cache = cache<OffersResult>(Duration.ofMinutes(30)),
    )

    @Bean
    fun rateLimitFilter(@Value("\${livros.rate-limit.per-minute:30}") perMinute: Int) = RateLimitFilter(perMinute)

    private fun <V : Any> cache(ttl: Duration): Cache<String, V> =
        Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(1_000).build()
}