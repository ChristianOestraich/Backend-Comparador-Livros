package com.project.backendcomparadorlivros.application

import com.project.backendcomparadorlivros.domain.model.OfferMatch
import com.project.backendcomparadorlivros.domain.model.SourceState
import com.project.backendcomparadorlivros.domain.model.SourceStatus
import com.project.backendcomparadorlivros.domain.port.PriceSource
import com.project.backendcomparadorlivros.support.FakeAi
import com.project.backendcomparadorlivros.support.FakeCatalog
import com.project.backendcomparadorlivros.support.FakeSource
import com.project.backendcomparadorlivros.support.SAPIENS
import com.project.backendcomparadorlivros.support.newCache
import com.project.backendcomparadorlivros.support.offer
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FindOffersUseCaseTest {

    private val catalog = FakeCatalog(byId = mapOf(SAPIENS.volumeId to SAPIENS))

    // Pela heurística: "L&PM" no título → MESMA_EDICAO; sem editora → INCERTO.
    private val confirmadaCara = offer("Sapiens Harari L&PM", "49.90", url = "https://a/1")
    private val confirmadaBarata = offer("Sapiens Harari L&PM Novo", "39.90", url = "https://a/2")
    private val incerta = offer("Sapiens Harari Livro Novo", "29.90", url = "https://a/3")

    private fun useCase(sources: List<PriceSource>, ai: FakeAi = FakeAi()) =
        FindOffersUseCase(catalog, sources, ai, HeuristicMatcher(), newCache())

    private fun ok(id: String, vararg offers: com.project.backendcomparadorlivros.domain.model.RawOffer) =
        FakeSource(id) { offers.toList() }

    @Test
    fun `edicao inexistente lanca EditionNotFound`() = runTest {
        assertFailsWith<EditionNotFound> { useCase(listOf(ok("a"))).execute("nao-existe") }
    }

    @Test
    fun `fonte lenta vira TIMEOUT e as outras seguem`() = runTest {
        val lenta = FakeSource("lenta") { delay(6_000); listOf(confirmadaCara) }
        val result = useCase(listOf(lenta, ok("rapida", confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(
            listOf(SourceStatus("lenta", SourceState.TIMEOUT), SourceStatus("rapida", SourceState.OK)),
            result.sources,
        )
        assertEquals(listOf("https://a/2"), result.confirmed.map { it.url })
    }

    @Test
    fun `fonte que lanca vira FAILED`() = runTest {
        val quebrada = FakeSource("quebrada") { error("boom") }
        val result = useCase(listOf(quebrada, ok("boa", confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(SourceState.FAILED, result.sources.first { it.id == "quebrada" }.status)
    }

    @Test
    fun `todas falham lanca NoSourceAvailable`() = runTest {
        val quebrada = FakeSource("quebrada") { error("boom") }
        val lenta = FakeSource("lenta") { delay(6_000); emptyList() }
        assertFailsWith<NoSourceAvailable> { useCase(listOf(quebrada, lenta)).execute(SAPIENS.volumeId) }
    }

    @Test
    fun `todas OK com zero ofertas devolve listas vazias sem lancar`() = runTest {
        val result = useCase(listOf(ok("a"), ok("b"))).execute(SAPIENS.volumeId)
        assertTrue(result.confirmed.isEmpty())
        assertTrue(result.uncertain.isEmpty())
        assertTrue(result.sources.all { it.status == SourceState.OK })
    }

    @Test
    fun `fonte demo aparece como DEMO`() = runTest {
        val demo = FakeSource("mercadolivre", isDemo = true) { listOf(confirmadaBarata) }
        val result = useCase(listOf(demo)).execute(SAPIENS.volumeId)
        assertEquals(SourceState.DEMO, result.sources.single().status)
    }

    @Test
    fun `preco zero e descartado`() = runTest {
        val gratis = offer("Sapiens Harari L&PM", "0.00", url = "https://a/zero")
        val result = useCase(listOf(ok("a", gratis, confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(listOf("https://a/2"), result.confirmed.map { it.url })
    }

    @Test
    fun `mesma url duas vezes vira uma oferta so`() = runTest {
        val result = useCase(listOf(ok("a", confirmadaBarata), ok("b", confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(1, result.confirmed.size)
    }

    @Test
    fun `ia nula usa a heuristica e separa confirmadas de incertas`() = runTest {
        val result = useCase(listOf(ok("a", confirmadaCara, incerta, confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(listOf("https://a/2", "https://a/1"), result.confirmed.map { it.url })
        assertEquals(listOf("https://a/3"), result.uncertain.map { it.url })
    }

    @Test
    fun `ia classifica parte e o resto vai pela heuristica`() = runTest {
        // IA rebaixa a/1 para INCERTO e não fala de a/2 (heurística → MESMA_EDICAO).
        val ai = FakeAi(
            classifyResult = mapOf(
                "https://a/1" to OfferMatch.INCERTO,
                "https://inventada" to OfferMatch.MESMA_EDICAO
            )
        )
        val result = useCase(listOf(ok("a", confirmadaCara, confirmadaBarata)), ai).execute(SAPIENS.volumeId)
        assertEquals(listOf("https://a/2"), result.confirmed.map { it.url })
        assertEquals(listOf("https://a/1"), result.uncertain.map { it.url })
    }

    @Test
    fun `listas ordenadas por preco crescente`() = runTest {
        val result = useCase(listOf(ok("a", confirmadaCara, confirmadaBarata))).execute(SAPIENS.volumeId)
        assertEquals(listOf(BigDecimal("39.90"), BigDecimal("49.90")), result.confirmed.map { it.price })
    }

    @Test
    fun `segunda chamada vem do cache`() = runTest {
        var calls = 0
        val contando = FakeSource("a") { calls++; listOf(confirmadaBarata) }
        val uc = useCase(listOf(contando))
        uc.execute(SAPIENS.volumeId)
        uc.execute(SAPIENS.volumeId)
        assertEquals(1, calls)
    }
}