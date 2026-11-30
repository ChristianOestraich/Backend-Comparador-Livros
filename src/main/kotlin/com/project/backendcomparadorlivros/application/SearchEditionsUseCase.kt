package com.project.backendcomparadorlivros.application

import com.github.benmanes.caffeine.cache.Cache
import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.domain.port.BookAiService
import com.project.backendcomparadorlivros.domain.port.BookCatalog
import kotlinx.coroutines.CancellationException

data class SearchResult(val editions: List<Edition>, val aiUsed: Boolean)

class SearchEditionsUseCase(
    private val catalog: BookCatalog,
    private val ai: BookAiService,
    private val cache: Cache<String, SearchResult>,
) {
    suspend fun execute(rawQuery: String): SearchResult {
        val text = rawQuery.trim()
        val key = text.lowercase()
        cache.getIfPresent(key)?.let { return it }

        val normalized = try {
            ai.normalize(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val query = normalized ?: NormalizedQuery(title = text, author = null)

        val result = SearchResult(rank(catalog.search(query)), aiUsed = normalized != null)
        cache.put(key, result)
        return result
    }

    /** pt+ISBN > pt > ISBN > resto; estável dentro do grupo; sem duplicatas de ISBN; máx. 10. */
    private fun rank(editions: List<Edition>): List<Edition> =
        editions
            .distinctBy { it.isbn13 ?: "volume:${it.volumeId}" }
            .sortedBy { group(it) }
            .take(MAX_RESULTS)

    private fun group(e: Edition): Int {
        val pt = e.language?.lowercase()?.startsWith("pt") == true
        val isbn = !e.isbn13.isNullOrBlank()
        return when {
            pt && isbn -> 0
            pt -> 1
            isbn -> 2
            else -> 3
        }
    }

    companion object {
        const val MAX_RESULTS = 10
    }
}