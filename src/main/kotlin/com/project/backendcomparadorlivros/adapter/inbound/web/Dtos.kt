package com.project.backendcomparadorlivros.adapter.inbound.web

import com.project.backendcomparadorlivros.application.SearchResult
import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.Offer
import com.project.backendcomparadorlivros.domain.model.OffersResult
import java.math.BigDecimal

data class EditionDto(
    val volumeId: String,
    val title: String,
    val authors: List<String>,
    val publisher: String?,
    val year: Int?,
    val isbn13: String?,
    val language: String?,
    val thumbnailUrl: String?,
)

data class OfferDto(
    val store: String,
    val title: String,
    val price: BigDecimal,
    val currency: String,
    val url: String,
    val freeShipping: Boolean?,
)

data class SourceDto(val id: String, val status: String)

data class SearchResponse(val editions: List<EditionDto>, val aiUsed: Boolean)

data class OffersResponse(
    val edition: EditionDto,
    val confirmed: List<OfferDto>,
    val uncertain: List<OfferDto>,
    val sources: List<SourceDto>,
)

data class ErrorBody(val code: String, val message: String)

fun Edition.toDto() = EditionDto(volumeId, title, authors, publisher, year, isbn13, language, thumbnailUrl)

fun Offer.toDto() = OfferDto(store, title, price, currency, url, freeShipping)

fun SearchResult.toResponse() = SearchResponse(editions.map { it.toDto() }, aiUsed)

fun OffersResult.toResponse() = OffersResponse(
    edition = edition.toDto(),
    confirmed = confirmed.map { it.toDto() },
    uncertain = uncertain.map { it.toDto() },
    sources = sources.map { SourceDto(it.id, it.status.name) },
)