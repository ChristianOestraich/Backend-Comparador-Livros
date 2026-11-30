package com.project.backendcomparadorlivros.application

import com.project.backendcomparadorlivros.domain.model.NormalizedQuery
import com.project.backendcomparadorlivros.support.FakeAi
import com.project.backendcomparadorlivros.support.FakeCatalog
import com.project.backendcomparadorlivros.support.edition
import com.project.backendcomparadorlivros.support.newCache
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchEditionsUseCaseTest {

    private fun useCase(catalog: FakeCatalog, ai: FakeAi = FakeAi()) =
        SearchEditionsUseCase(catalog, ai, newCache())

    @Test
    fun `ia nula usa o texto cru e aiUsed false`() = runTest {
        val catalog = FakeCatalog()
        val result = useCase(catalog).execute("  sapiens harrari  ")
        assertEquals(NormalizedQuery("sapiens harrari", null), catalog.lastQuery)
        assertFalse(result.aiUsed)
    }

    @Test
    fun `ia ok passa a consulta normalizada e aiUsed true`() = runTest {
        val catalog = FakeCatalog()
        val normalized = NormalizedQuery("Sapiens", "Harari")
        val result = useCase(catalog, FakeAi(normalizeResult = normalized)).execute("sapiens harrari")
        assertEquals(normalized, catalog.lastQuery)
        assertTrue(result.aiUsed)
    }

    @Test
    fun `ordena pt com isbn primeiro, depois pt, depois isbn, depois resto`() = runTest {
        val semNada = edition("1", language = "en", isbn13 = null)
        val soIsbn = edition("2", language = "en")
        val soPt = edition("3", language = "pt-BR", isbn13 = null)
        val ptIsbn = edition("4", language = "pt")
        val catalog = FakeCatalog(searchResult = listOf(semNada, soIsbn, soPt, ptIsbn))
        val ids = useCase(catalog).execute("x").editions.map { it.volumeId }
        assertEquals(listOf("4", "3", "2", "1"), ids)
    }

    @Test
    fun `remove duplicatas por isbn`() = runTest {
        val a = edition("a", isbn13 = "9780000000001")
        val b = edition("b", isbn13 = "9780000000001")
        val result = useCase(FakeCatalog(searchResult = listOf(a, b))).execute("x")
        assertEquals(listOf("a"), result.editions.map { it.volumeId })
    }

    @Test
    fun `segunda chamada igual vem do cache`() = runTest {
        val catalog = FakeCatalog()
        val uc = useCase(catalog)
        uc.execute("Sapiens")
        uc.execute(" sapiens ")
        assertEquals(1, catalog.searchCalls)
    }

    @Test
    fun `limita a 10 resultados`() = runTest {
        val catalog = FakeCatalog(searchResult = (1..15).map { edition("$it") })
        assertEquals(10, useCase(catalog).execute("x").editions.size)
    }
}