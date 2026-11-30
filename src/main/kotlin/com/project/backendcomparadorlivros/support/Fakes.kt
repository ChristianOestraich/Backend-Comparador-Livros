package com.project.backendcomparadorlivros.support

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.RawOffer
import com.project.backendcomparadorlivros.domain.port.BookAiService
import com.project.backendcomparadorlivros.domain.port.BookCatalog
import com.project.backendcomparadorlivros.domain.port.PriceSource
import java.math.BigDecimal

val SAPIENS = Edition(
    volumeId = "v-sapiens",
    title = "Sapiens",
    authors = listOf("Yuval Noah Harari"),
    publisher = "L&PM",
    year = 2015,
    isbn13 = "9788525432186",
    language = "pt",
    thumbnailUrl = null,
)

fun edition(
    id: String,
    language: String? = "pt",
    isbn13: String? = "978$id",
    title: String = "Livro $id",
) = Edition(id, title, listOf("Autor"), "Editora", 2020, isbn13, language, null)

fun offer(
    title: String,
    price: String,
    url: String = "https://loja/${title.hashCode()}",
    isbn13: String? = null,
    sourceId: String = "fake",
) = RawOffer(sourceId, "Loja $sourceId", title, BigDecimal(price), url, freeShipping = null, isbn13 = isbn13)

fun <V : Any> newCache(): Cache<String, V> = Caffeine.newBuilder().build()

class FakeCatalog(
    private val searchResult: List<Edition> = emptyList(),
    private val byId: Map<String, Edition> = emptyMap(),
) : BookCatalog {
    var searchCalls = 0
    var getCalls = 0
    var lastQuery: NormalizedQuery? = null

    override suspend fun search(q: NormalizedQuery): List<Edition> {
        searchCalls++
        lastQuery = q
        return searchResult
    }

    override suspend fun getEdition(volumeId: String): Edition? {
        getCalls++
        return byId[volumeId]
    }
}

class FakeSource(
    override val id: String,
    override val isDemo: Boolean = false,
    private val behavior: suspend (Edition) -> List<RawOffer>,
) : PriceSource {
    override suspend fun findOffers(edition: Edition): List<RawOffer> = behavior(edition)
}

class FakeAi(
    private val normalizeResult: NormalizedQuery? = null,
    private val classifyResult: Map<String, OfferMatch>? = null,
) : BookAiService {
    override suspend fun normalize(userText: String): NormalizedQuery? = normalizeResult
    override suspend fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch>? = classifyResult
}