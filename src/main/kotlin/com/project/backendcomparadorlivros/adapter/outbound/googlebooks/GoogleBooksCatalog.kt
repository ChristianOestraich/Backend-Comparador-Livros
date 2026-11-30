package com.project.backendcomparadorlivros.adapter.outbound.googlebooks

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.domain.port.BookCatalog
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import org.springframework.web.reactive.function.client.bodyToMono
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.time.Duration

/**
 * Catálogo via Google Books API.
 * O WebClient já deve vir com baseUrl = https://www.googleapis.com/books/v1
 * Sem [apiKey] a cota anônima do Google pode ser zero (HTTP 429).
 */
class GoogleBooksCatalog(
    private val webClient: WebClient,
    private val apiKey: String? = null,
    private val timeout: Duration = Duration.ofSeconds(5),
    private val mapper: JsonMapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build(),
) : BookCatalog {

    override suspend fun search(q: NormalizedQuery): List<Edition> {
        val terms = buildString {
            append("intitle:").append(q.title)
            q.author?.takeIf { it.isNotBlank() }?.let { append(" inauthor:").append(it) }
        }
        val body = webClient.get()
            .uri { b ->
                b.path("/volumes")
                    .queryParam("q", "{q}")
                    .queryParam("printType", "books")
                    .queryParam("maxResults", MAX_RESULTS)
                    .also { builder -> key()?.let { builder.queryParam("key", it) } }
                    .build(terms)
            }
            .retrieve()
            .bodyToMono<String>()
            .timeout(timeout)
            .awaitSingle()
        return mapper.readValue(body, VolumesResponse::class.java).items.orEmpty().mapNotNull { it.toEdition() }
    }

    override suspend fun getEdition(volumeId: String): Edition? =
        try {
            val body = webClient.get()
                .uri { b ->
                    b.path("/volumes/{id}")
                        .also { builder -> key()?.let { builder.queryParam("key", it) } }
                        .build(volumeId)
                }
                .retrieve()
                .bodyToMono<String>()
                .timeout(timeout)
                .awaitSingle()
            mapper.readValue(body, Volume::class.java).toEdition()
        } catch (e: WebClientResponseException.NotFound) {
            null
        }

    private fun key(): String? = apiKey?.takeIf { it.isNotBlank() }

    companion object {
        const val MAX_RESULTS = 20
    }
}

// --- Formato da resposta (só os campos usados) ---

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class VolumesResponse(val items: List<Volume>? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class Volume(val id: String, val volumeInfo: VolumeInfo? = null) {
    fun toEdition(): Edition? {
        val info = volumeInfo ?: return null
        val title = info.title?.takeIf { it.isNotBlank() } ?: return null
        return Edition(
            volumeId = id,
            title = title,
            authors = info.authors.orEmpty(),
            publisher = info.publisher,
            year = info.publishedDate?.take(4)?.toIntOrNull(),
            isbn13 = info.industryIdentifiers?.firstOrNull { it.type == "ISBN_13" }?.identifier,
            language = info.language,
            thumbnailUrl = info.imageLinks?.thumbnail?.replaceFirst(Regex("^http:"), "https:"),
        )
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class VolumeInfo(
    val title: String? = null,
    val authors: List<String>? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val industryIdentifiers: List<IndustryIdentifier>? = null,
    val language: String? = null,
    val imageLinks: ImageLinks? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class IndustryIdentifier(val type: String? = null, val identifier: String? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class ImageLinks(val thumbnail: String? = null)