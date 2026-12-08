package com.carlosamaral.petlives.shared.web

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.InvalidCursorException
import com.carlosamaral.petlives.shared.domain.ProblemException
import com.carlosamaral.petlives.shared.domain.ProblemType
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.resource.NoResourceFoundException
import tools.jackson.databind.exc.MismatchedInputException

/** Converte toda falha em `application/problem+json` (contratos-api §1.3 e §10). Nunca vaza detalhe interno nem PII. */
@RestControllerAdvice
class ProblemHandler(private val writer: ProblemWriter) {
    private val log = LoggerFactory.getLogger(ProblemHandler::class.java)

    private fun respond(
        request: HttpServletRequest,
        type: ProblemType,
        detail: String?,
        status: Int = type.status,
        errors: List<FieldError> = emptyList(),
        extras: Map<String, Any?> = emptyMap(),
    ): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(writer.body(type, status, detail, request.requestURI, errors, extras))

    @ExceptionHandler(ProblemException::class)
    fun problem(e: ProblemException, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        val builder = ResponseEntity.status(e.status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
        // 429: o cliente (e o nginx) sabe quanto esperar sem interpretar o corpo.
        (e.extras["retryAfterSeconds"] as? Number)?.let { builder.header("Retry-After", it.toLong().toString()) }
        return builder.body(writer.body(e.type, e.status, e.detail, request.requestURI, e.errors, e.extras))
    }

    @ExceptionHandler(InvalidCursorException::class)
    fun invalidCursor(e: InvalidCursorException, request: HttpServletRequest) =
        respond(request, ProblemType.VALIDATION_ERROR, "Há campos inválidos.", errors = listOf(FieldError("cursor", "INVALID_FORMAT", "Cursor inválido.")))

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(e: HttpMessageNotReadableException, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        val cause = e.cause
        val errors = if (cause is MismatchedInputException) {
            val path = cause.path.joinToString(".") { it.propertyName ?: "[${it.index}]" }.ifBlank { "body" }
            listOf(FieldError(path, "INVALID_FORMAT", "Valor em formato inválido."))
        } else {
            listOf(FieldError("body", "INVALID_FORMAT", "Corpo da requisição ausente ou malformado."))
        }
        return respond(request, ProblemType.VALIDATION_ERROR, "Corpo da requisição inválido.", errors = errors)
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun typeMismatch(e: MethodArgumentTypeMismatchException, request: HttpServletRequest) =
        respond(request, ProblemType.VALIDATION_ERROR, "Há campos inválidos.", errors = listOf(FieldError(e.name, "INVALID_FORMAT", "Valor em formato inválido.")))

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun missingParameter(e: MissingServletRequestParameterException, request: HttpServletRequest) =
        respond(request, ProblemType.VALIDATION_ERROR, "Há campos inválidos.", errors = listOf(FieldError(e.parameterName, "REQUIRED", "Parâmetro obrigatório.")))

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun methodNotAllowed(e: HttpRequestMethodNotSupportedException, request: HttpServletRequest) =
        respond(request, ProblemType.VALIDATION_ERROR, "Método HTTP não suportado nesta rota.", status = 405)

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun mediaType(e: HttpMediaTypeNotSupportedException, request: HttpServletRequest) =
        respond(request, ProblemType.VALIDATION_ERROR, "Tipo de conteúdo não suportado.", status = 415)

    @ExceptionHandler(NoResourceFoundException::class)
    fun noResource(e: NoResourceFoundException, request: HttpServletRequest) =
        respond(request, ProblemType.NOT_FOUND, "Rota não encontrada.")

    @ExceptionHandler(AccessDeniedException::class)
    fun accessDenied(e: AccessDeniedException, request: HttpServletRequest) =
        respond(request, ProblemType.FORBIDDEN, "Seu perfil não permite esta operação.")

    @ExceptionHandler(AuthenticationException::class)
    fun authentication(e: AuthenticationException, request: HttpServletRequest) =
        respond(request, ProblemType.UNAUTHORIZED, "Sessão ausente ou inválida. Faça login novamente.")

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        // Mensagens de exceção de banco podem conter valores (PII): registra só a classe e o id de correlação.
        log.error("Erro interno inesperado: {} (causa raiz: {})", e.javaClass.name, rootOf(e).javaClass.name)
        return respond(request, ProblemType.INTERNAL_ERROR, null)
    }

    private fun rootOf(e: Throwable): Throwable {
        var t = e
        while (t.cause != null && t.cause !== t) t = t.cause!!
        return t
    }
}
