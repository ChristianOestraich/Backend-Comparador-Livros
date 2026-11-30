package com.project.backendcomparadorlivros.domain.port

import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.RawOffer

/**
 * IA opcional. Retornar `null` significa "não consegui, use o fallback".
 * Implementações não devem lançar exceção.
 */
interface BookAiService {
    suspend fun normalize(userText: String): NormalizedQuery?

    /** Chave do mapa = [RawOffer.url]. */
    suspend fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch>?
}