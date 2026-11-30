package com.project.backendcomparadorlivros.application.matching

import com.project.backendcomparadorlivros.application.HeuristicMatcher
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.support.SAPIENS
import com.project.backendcomparadorlivros.support.offer
import kotlin.test.Test
import kotlin.test.assertEquals

class HeuristicMatcherTest {

    private val matcher = HeuristicMatcher()

    private fun match(title: String, isbn13: String? = null) =
        matcher.classifyOne(SAPIENS, offer(title, "40.00", isbn13 = isbn13))

    @Test
    fun `isbn igual e MESMA_EDICAO`() =
        assertEquals(OfferMatch.MESMA_EDICAO, match("Sapiens Harari", isbn13 = "978-85-254-3218-6"))

    @Test
    fun `isbn diferente e OUTRA_EDICAO`() =
        assertEquals(OfferMatch.OUTRA_EDICAO, match("Sapiens Harari", isbn13 = "9788535933925"))

    @Test
    fun `marcador de pagina nao e livro`() =
        assertEquals(OfferMatch.NAO_E_LIVRO, match("Marcador de Página Sapiens"))

    @Test
    fun `capa dura e OUTRA_EDICAO`() =
        assertEquals(OfferMatch.OUTRA_EDICAO, match("Sapiens Capa Dura Harari"))

    @Test
    fun `autor e editora sem isbn e MESMA_EDICAO`() =
        assertEquals(OfferMatch.MESMA_EDICAO, match("Sapiens Harari L&PM Novo"))

    @Test
    fun `so autor sem editora e INCERTO`() =
        assertEquals(OfferMatch.INCERTO, match("Sapiens Harari Livro Novo"))

    @Test
    fun `outro livro do mesmo autor nao e o livro`() =
        assertEquals(OfferMatch.NAO_E_LIVRO, match("Homo Deus Harari"))

    @Test
    fun `ignora acento, caixa e simbolos da editora`() =
        assertEquals(OfferMatch.MESMA_EDICAO, match("Sápiens HARARI lpm"))

    @Test
    fun `classify usa a url como chave`() {
        val a = offer("Sapiens Harari L&PM", "40.00", url = "https://a")
        val b = offer("Caneca Sapiens", "20.00", url = "https://b")
        val result = matcher.classify(SAPIENS, listOf(a, b))
        assertEquals(mapOf("https://a" to OfferMatch.MESMA_EDICAO, "https://b" to OfferMatch.NAO_E_LIVRO), result)
    }
}