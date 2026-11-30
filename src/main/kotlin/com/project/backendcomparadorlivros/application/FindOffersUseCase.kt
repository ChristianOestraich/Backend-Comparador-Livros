package com.project.backendcomparadorlivros.application

import com.github.benmanes.caffeine.cache.Cache
import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.Offer
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.OffersResult
import com.project.backendcomparadorlivros.domain.model.RawOffer
import com.project.backendcomparadorlivros.domain.model.SourceState
import com.project.backendcomparadorlivros.domain.model.SourceStatus
import com.project.backendcomparadorlivros.domain.port.BookAiService
import com.project.backendcomparadorlivros.domain.port.BookCatalog
import com.project.backendcomparadorlivros.domain.port.PriceSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal

class FindOffersUseCase(
    private val catalog: BookCatalog,
    private val sources: List<PriceSource>,
    private val ai: BookAiService,
    private val matcher: HeuristicMatcher,
    private val cache: Cache<String, OffersResult>,
    private val sourceTimeoutMs: Long = 5_000,
    private val aiTimeoutMs: Long = 4_000,
) {
    suspend fun execute(volumeId: String): OffersResult {
        cache.getIfPresent(volumeId)?.let { return it }

        val edition = catalog.getEdition(volumeId) ?: throw EditionNotFound(volumeId)

        val fetched = coroutineScope {
            sources.map { source -> async { fetch(source, edition) } }.awaitAll()
        }
        val statuses = fetched.map { it.first }
        if (statuses.all { it.status == SourceState.FAILED || it.status == SourceState.TIMEOUT }) {
            throw NoSourceAvailable()
        }

        val offers = fetched
            .flatMap { it.second }
            .filter { it.price > BigDecimal.ZERO }
            .distinctBy { it.url }
        val matches = classify(edition, offers)

        val result = OffersResult(
            edition = edition,
            confirmed = offers.selectSorted(matches, OfferMatch.MESMA_EDICAO),
            uncertain = offers.selectSorted(matches, OfferMatch.INCERTO),
            sources = statuses,
        )
        cache.put(volumeId, result)
        return result
    }

    private suspend fun fetch(source: PriceSource, edition: Edition): Pair<SourceStatus, List<RawOffer>> =
        try {
            val offers = withTimeoutOrNull(sourceTimeoutMs) { source.findOffers(edition) }
            if (offers == null) {
                SourceStatus(source.id, SourceState.TIMEOUT) to emptyList()
            } else {
                val state = if (source.isDemo) SourceState.DEMO else SourceState.OK
                SourceStatus(source.id, state) to offers
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SourceStatus(source.id, SourceState.FAILED) to emptyList()
        }

    /** IA primeiro; o que ela não classificar (ou se falhar) vai pela heurística. */
    private suspend fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch> {
        if (offers.isEmpty()) return emptyMap()
        val heuristic = matcher.classify(edition, offers)
        val fromAi: Map<String, OfferMatch>? = try {
            withTimeoutOrNull(aiTimeoutMs) { ai.classify(edition, offers) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (fromAi == null) return heuristic
        return offers.associate { it.url to (fromAi[it.url] ?: heuristic.getValue(it.url)) }
    }

    private fun List<RawOffer>.selectSorted(matches: Map<String, OfferMatch>, wanted: OfferMatch): List<Offer> =
        filter { matches[it.url] == wanted }
            .sortedBy { it.price }
            .map { Offer(store = it.store, title = it.title, price = it.price, url = it.url, freeShipping = it.freeShipping) }
}