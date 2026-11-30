package com.project.backendcomparadorlivros.adapter.outbound.gemini

import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.RawOffer
import com.project.backendcomparadorlivros.domain.port.BookAiService

/** Usado quando não há GEMINI_API_KEY: sempre manda para o fallback. */
class NoOpAiService : BookAiService {
    override suspend fun normalize(userText: String): NormalizedQuery? = null
    override suspend fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch>? = null
}