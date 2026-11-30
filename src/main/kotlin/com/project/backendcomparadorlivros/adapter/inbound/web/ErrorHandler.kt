package com.project.backendcomparadorlivros.adapter.inbound.web

import com.project.backendcomparadorlivros.application.EditionNotFound
import com.project.backendcomparadorlivros.application.NoSourceAvailable
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ErrorHandler {
    private val log = LoggerFactory.getLogger(ErrorHandler::class.java)

    @ExceptionHandler(InvalidQuery::class)
    fun invalidQuery(e: InvalidQuery) = respond(HttpStatus.BAD_REQUEST, "INVALID_QUERY", e.message!!)

    @ExceptionHandler(EditionNotFound::class)
    fun notFound(e: EditionNotFound) = respond(HttpStatus.NOT_FOUND, "EDITION_NOT_FOUND", e.message!!)

    @ExceptionHandler(NoSourceAvailable::class)
    fun noSource(e: NoSourceAvailable) = respond(HttpStatus.SERVICE_UNAVAILABLE, "NO_SOURCE_AVAILABLE", e.message!!)

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception): ResponseEntity<ErrorBody> {
        log.error("Erro inesperado", e)
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL", "Erro interno. Tente novamente.")
    }

    private fun respond(status: HttpStatus, code: String, message: String): ResponseEntity<ErrorBody> =
        ResponseEntity.status(status).body(ErrorBody(code, message))
}