package com.project.backendcomparadorlivros.domain.port

import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.RawOffer

interface PriceSource {
    val id: String
    val isDemo: Boolean

    /** Deve devolver apenas ofertas de livro NOVO. */
    suspend fun findOffers(edition: Edition): List<RawOffer>
}