package com.carlosamaral.petlives.shared.domain

import com.fasterxml.jackson.annotation.JsonInclude

/** Catálogo de erros (contratos-api §10). `type` = `urn:petlives:problem:<slug>`. */
enum class ProblemType(val slug: String, val status: Int, val title: String) {
    VALIDATION_ERROR("validation-error", 400, "Dados inválidos"),
    INVALID_CREDENTIALS("invalid-credentials", 401, "Credenciais inválidas"),
    INVALID_REFRESH_TOKEN("invalid-refresh-token", 401, "Refresh token inválido"),
    REFRESH_TOKEN_REUSED("refresh-token-reused", 401, "Refresh token reutilizado"),
    TOKEN_EXPIRED("token-expired", 401, "Sessão expirada"),
    UNAUTHORIZED("unauthorized", 401, "Não autenticado"),
    FORBIDDEN("forbidden", 403, "Acesso negado"),
    ADMIN_CANNOT_RECORD_CLINICAL("admin-cannot-record-clinical", 403, "Administrador não registra dado clínico"),
    ACCOUNT_INACTIVE("account-inactive", 403, "Conta inativa"),
    NOT_FOUND("not-found", 404, "Não encontrado"),
    ID_ALREADY_USED("id-already-used", 409, "Identificador já utilizado"),
    EMAIL_ALREADY_USED("email-already-used", 409, "E-mail já utilizado"),
    DOCUMENT_ALREADY_USED("document-already-used", 409, "Documento já utilizado"),
    CODE_ALREADY_USED("code-already-used", 409, "Código já utilizado"),
    IDENTIFIER_ALREADY_USED("identifier-already-used", 409, "Identificação já utilizada"),
    FIELD_CONFLICT("field-conflict", 409, "Conflito de edição"),
    VERSION_CONFLICT("version-conflict", 409, "Conflito de versão"),
    INVALID_ALERT_TRANSITION("invalid-alert-transition", 409, "Transição de alerta inválida"),
    CONFLICT_ALREADY_RESOLVED("conflict-already-resolved", 409, "Conflito já resolvido"),
    ENCOUNTER_ALREADY_OPEN("encounter-already-open", 409, "Já existe atendimento aberto"),
    ANAMNESIS_ALREADY_RECORDED("anamnesis-already-recorded", 409, "Anamnese já registrada"),
    FEEDING_PLAN_ALREADY_ACTIVE("feeding-plan-already-active", 409, "Plano alimentar já ativo"),
    EXECUTION_ALREADY_RECORDED("execution-already-recorded", 409, "Execução já registrada"),
    EXPORT_ALREADY_RUNNING("export-already-running", 409, "Exportação em andamento"),
    RESET_TOKEN_EXPIRED("reset-token-expired", 410, "Link de redefinição expirado"),
    HARD_LIMIT_VIOLATION("hard-limit-violation", 422, "Valor fora do limite aceito"),
    ENCOUNTER_EMPTY("encounter-empty", 422, "Atendimento vazio"),
    ENCOUNTER_NOT_OPEN("encounter-not-open", 422, "Atendimento não está aberto"),
    EVENT_IN_FUTURE("event-in-future", 422, "Data no futuro"),
    GENEALOGY_INVALID("genealogy-invalid", 422, "Genealogia inválida"),
    BREED_SPECIES_MISMATCH("breed-species-mismatch", 422, "Raça não pertence à espécie"),
    INVALID_SEX_FOR_EVENT("invalid-sex-for-event", 422, "Sexo incompatível com o evento"),
    NOT_A_SCHEDULED_OCCURRENCE("not-a-scheduled-occurrence", 422, "Ocorrência não prevista no plano"),
    LOT_EXPIRED("lot-expired", 422, "Lote vencido"),
    INVALID_LINKS("invalid-links", 422, "Vínculos inválidos"),
    PROFILE_IMMUTABLE("profile-immutable", 422, "Perfil não pode ser alterado"),
    CANNOT_DELETE_SELF("cannot-delete-self", 422, "Não é possível excluir o próprio usuário"),
    COMPANY_HAS_ACTIVE_ADDRESSES("company-has-active-addresses", 422, "Empresa possui endereços ativos"),
    ADDRESS_HAS_ACTIVE_ANIMALS("address-has-active-animals", 422, "Endereço possui animais ativos"),
    TUTOR_HAS_ANIMALS("tutor-has-animals", 422, "Tutor possui animais"),
    TUTOR_ANONYMIZED("tutor-anonymized", 422, "Tutor anonimizado"),
    TUTOR_ALREADY_ANONYMIZED("tutor-already-anonymized", 422, "Tutor já anonimizado"),
    ALREADY_VALIDATED("already-validated", 422, "Cadastro já validado"),
    SUGGESTION_ALREADY_REVIEWED("suggestion-already-reviewed", 422, "Sugestão já revisada"),
    VERSION_REJECTED("version-rejected", 422, "Versão preterida"),
    IMMUTABLE_RECORD("immutable-record", 422, "Registro imutável"),
    IDEMPOTENCY_KEY_REUSE("idempotency-key-reuse", 422, "Chave de idempotência reutilizada"),
    ACCOUNT_LOCKED("account-locked", 423, "Conta bloqueada"),
    TOO_MANY_REQUESTS("too-many-requests", 429, "Muitas requisições"),
    INTERNAL_ERROR("internal-error", 500, "Erro interno");

    val urn: String get() = "urn:petlives:problem:$slug"
}

/** Erro de campo de um `Problem` (contratos-api §1.3). */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class FieldError(
    val field: String,
    val code: String,
    val message: String,
    val rejectedValue: Any? = null,
    val min: Number? = null,
    val max: Number? = null,
    val unit: String? = null,
    val suggestion: Number? = null,
)

/** Exceção que vira resposta RFC 7807 (`application/problem+json`). Mensagens em pt-BR e sem dados pessoais. */
class ProblemException(
    val type: ProblemType,
    val detail: String? = null,
    val errors: List<FieldError> = emptyList(),
    val extras: Map<String, Any?> = emptyMap(),
    val status: Int = type.status,
) : RuntimeException("${type.slug}: ${detail ?: type.title}")

/** Fábricas para os problemas mais comuns. */
object Problems {
    fun notFound(detail: String? = null) = ProblemException(ProblemType.NOT_FOUND, detail ?: "Recurso não encontrado.")
    fun forbidden(detail: String? = null) = ProblemException(ProblemType.FORBIDDEN, detail ?: "Seu perfil não permite esta operação.")
    fun validation(errors: List<FieldError>, detail: String? = null) =
        ProblemException(ProblemType.VALIDATION_ERROR, detail ?: "Há campos inválidos.", errors)
    fun validation(field: String, code: String, message: String) = validation(listOf(FieldError(field, code, message)))
    fun of(type: ProblemType, detail: String?, vararg errors: FieldError) = ProblemException(type, detail, errors.toList())
}

/** Coletor de erros de campo para validações manuais. */
class FieldErrors {
    private val list = ArrayList<FieldError>()
    val isEmpty: Boolean get() = list.isEmpty()
    fun add(field: String, code: String, message: String, rejectedValue: Any? = null) {
        list += FieldError(field, code, message, rejectedValue)
    }
    fun add(error: FieldError) { list += error }
    fun addAll(errors: Collection<FieldError>) { list += errors }
    fun all(): List<FieldError> = list.toList()
    fun throwIfAny() {
        if (list.isNotEmpty()) throw Problems.validation(list.toList())
    }
}
