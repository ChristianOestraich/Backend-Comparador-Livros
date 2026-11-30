package com.project.backendcomparadorlivros.domain.port

import com.project.backendcomparadorlivros.domain.model.Edition
import com.project.backendcomparadorlivros.domain.model.NormalizedQuery

interface BookCatalog {
    suspend fun search(q: NormalizedQuery): List<Edition>
    suspend fun getEdition(volumeId: String): Edition?
}
