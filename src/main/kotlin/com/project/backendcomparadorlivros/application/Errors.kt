package com.project.backendcomparadorlivros.application

class EditionNotFound(val volumeId: String) : RuntimeException("Edição não encontrada: $volumeId")

class NoSourceAvailable : RuntimeException("Nenhuma fonte de preço respondeu")