package com.project.backendcomparadorlivros.adapter.inbound.web

import com.project.backendcomparadorlivros.application.FindOffersUseCase
import com.project.backendcomparadorlivros.application.SearchEditionsUseCase
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

class InvalidQuery : RuntimeException("Informe o nome do livro (até $MAX_QUERY_LENGTH caracteres).")

const val MAX_QUERY_LENGTH = 200

@RestController
@RequestMapping("/api/books")
class BooksController(
    private val searchEditions: SearchEditionsUseCase,
    private val findOffers: FindOffersUseCase,
) {
    @GetMapping("/search")
    suspend fun search(@RequestParam(name = "q", required = false) q: String?): SearchResponse {
        if (q == null || q.isBlank() || q.length > MAX_QUERY_LENGTH) throw InvalidQuery()
        return searchEditions.execute(q).toResponse()
    }

    @GetMapping("/{volumeId}/offers")
    suspend fun offers(@PathVariable volumeId: String): OffersResponse =
        findOffers.execute(volumeId).toResponse()
}