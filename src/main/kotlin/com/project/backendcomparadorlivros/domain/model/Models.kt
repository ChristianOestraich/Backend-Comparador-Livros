package com.project.backendcomparadorlivros.domain.model

import java.math.BigDecimal

/** Consulta já interpretada (pela IA ou pelo fallback). */
data class NormalizedQuery(val title: String, val author: String?)

/** Uma edição específica de um livro (vinda do catálogo). */
data class Edition(
    val volumeId: String,
    val title: String,
    val authors: List<String>,
    val publisher: String?,
    val year: Int?,
    val isbn13: String?,
    val language: String?,
    val thumbnailUrl: String?,
)

/** Oferta como veio da fonte, antes de classificar. Fontes só devolvem itens NOVOS. */
data class RawOffer(
    val sourceId: String,
    val store: String,
    val title: String,
    val price: BigDecimal,
    val url: String,
    val freeShipping: Boolean?,
    val isbn13: String?,
)

enum class OfferMatch { MESMA_EDICAO, INCERTO, OUTRA_EDICAO, NAO_E_LIVRO }

enum class SourceState { OK, FAILED, TIMEOUT, DEMO }

data class SourceStatus(val id: String, val status: SourceState)

/** Oferta pronta para exibir. */
data class Offer(
    val store: String,
    val title: String,
    val price: BigDecimal,
    val currency: String = "BRL",
    val url: String,
    val freeShipping: Boolean?,
)

data class OffersResult(
    val edition: Edition,
    val confirmed: List<Offer>,
    val uncertain: List<Offer>,
    val sources: List<SourceStatus>,
)