package com.project.backendcomparadorlivros.application

import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.RawOffer
import java.text.Normalizer

/**
 * Classificação de ofertas sem IA. Regras aplicadas em ordem:
 * 1. termo de "não é livro" no título → NAO_E_LIVRO
 * 2. faltam palavras significativas do título da edição → NAO_E_LIVRO
 * 3. ambos têm ISBN → igual = MESMA_EDICAO, diferente = OUTRA_EDICAO
 * 4. marcador de edição presente na oferta e ausente na edição → OUTRA_EDICAO
 * 5. sobrenome do autor + editora presentes → MESMA_EDICAO, senão INCERTO
 */
class HeuristicMatcher {

    fun classify(edition: Edition, offers: List<RawOffer>): Map<String, OfferMatch> =
        offers.associate { it.url to classifyOne(edition, it) }

    fun classifyOne(edition: Edition, offer: RawOffer): OfferMatch {
        val offerText = normalize(offer.title)
        val offerPadded = " $offerText "
        val offerWords = offerText.split(" ").filter { it.isNotBlank() }.toSet()

        if (NON_BOOK_TERMS.any { offerPadded.contains(" $it ") }) return OfferMatch.NAO_E_LIVRO

        val editionText = normalize(edition.title)
        val editionWords = editionText.split(" ").filter { it.isNotBlank() }
        val significant = editionWords.filter { it.length >= 4 }.ifEmpty { editionWords }
        if (!offerWords.containsAll(significant)) return OfferMatch.NAO_E_LIVRO

        val offerIsbn = offer.isbn13?.filter(Char::isDigit).orEmpty()
        val editionIsbn = edition.isbn13?.filter(Char::isDigit).orEmpty()
        if (offerIsbn.isNotEmpty() && editionIsbn.isNotEmpty()) {
            return if (offerIsbn == editionIsbn) OfferMatch.MESMA_EDICAO else OfferMatch.OUTRA_EDICAO
        }

        val editionPadded = " $editionText "
        if (EDITION_MARKERS.any { offerPadded.contains(" $it ") && !editionPadded.contains(" $it ") }) {
            return OfferMatch.OUTRA_EDICAO
        }

        val hasAuthor = edition.authors
            .mapNotNull { author -> normalize(author).split(" ").lastOrNull { it.isNotBlank() } }
            .any { it in offerWords }
        val publisher = edition.publisher?.let(::compact)
        val hasPublisher = publisher != null && publisher.length >= 3 && compact(offer.title).contains(publisher)

        return if (hasAuthor && hasPublisher) OfferMatch.MESMA_EDICAO else OfferMatch.INCERTO
    }

    companion object {
        private val NON_BOOK_TERMS = listOf("marcador", "capa avulsa", "poster", "ecobag", "caneca")
        private val EDITION_MARKERS = listOf(
            "capa dura", "box", "edicao de luxo", "edicao especial", "colecionador", "hq", "graphic novel",
        )
        private val DIACRITICS = Regex("\\p{M}+")
        private val NON_ALNUM = Regex("[^a-z0-9]+")

        /** minúsculas, sem acento, só letras/números separados por um espaço. */
        fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD)
                .replace(DIACRITICS, "")
                .lowercase()
                .replace(NON_ALNUM, " ")
                .trim()

        private fun compact(text: String): String = normalize(text).replace(" ", "")
    }
}