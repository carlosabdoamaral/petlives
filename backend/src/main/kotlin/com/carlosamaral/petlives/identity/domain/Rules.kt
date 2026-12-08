package com.carlosamaral.petlives.identity.domain

import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Profile
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Cardinalidade dos vínculos (contratos §5.1, modelo-dados §3.1):
 * ADMIN sem vínculos; VET 1..n empresas e ≥1 endereço; OBSERVER e TUTOR exatamente 1 empresa e ≥1 endereço;
 * todo endereço pertence a uma das empresas informadas; TUTOR exige `tutorId` da mesma empresa.
 */
object LinkRules {
    /**
     * @param addressCompany empresa de cada endereço informado (`null` = endereço inexistente)
     * @param unknownCompanyIds empresas informadas que não existem
     * @param tutorId tutor informado (perfil TUTOR)
     * @param tutorCompanyId empresa do tutor informado (`null` se inexistente)
     */
    fun validate(
        profile: Profile,
        companyIds: Set<UUID>,
        addressCompany: Map<UUID, UUID?>,
        unknownCompanyIds: Set<UUID> = emptySet(),
        tutorId: UUID? = null,
        tutorCompanyId: UUID? = null,
    ): List<FieldError> {
        val errors = ArrayList<FieldError>()
        val addressIds = addressCompany.keys
        when (profile) {
            Profile.ADMIN -> {
                if (companyIds.isNotEmpty()) errors += FieldError("companyIds", "NOT_ALLOWED", "Administrador não tem vínculo de empresa (acesso global).")
                if (addressIds.isNotEmpty()) errors += FieldError("addressIds", "NOT_ALLOWED", "Administrador não tem vínculo de endereço (acesso global).")
            }
            Profile.VET -> {
                if (companyIds.isEmpty()) errors += FieldError("companyIds", "REQUIRED", "Veterinário precisa de ao menos uma empresa.")
                if (addressIds.isEmpty()) errors += FieldError("addressIds", "REQUIRED", "Veterinário precisa de ao menos um endereço.")
            }
            Profile.OBSERVER, Profile.TUTOR -> {
                if (companyIds.size != 1) errors += FieldError("companyIds", "EXACTLY_ONE", "Este perfil exige exatamente uma empresa.")
                if (addressIds.isEmpty()) errors += FieldError("addressIds", "REQUIRED", "Informe ao menos um endereço.")
            }
        }
        unknownCompanyIds.forEach { errors += FieldError("companyIds", "NOT_FOUND", "Empresa inexistente.", it.toString()) }
        addressCompany.forEach { (addressId, company) ->
            when {
                company == null -> errors += FieldError("addressIds", "NOT_FOUND", "Endereço inexistente.", addressId.toString())
                company !in companyIds -> errors += FieldError("addressIds", "COMPANY_MISMATCH", "O endereço não pertence a uma das empresas informadas.", addressId.toString())
            }
        }
        if (profile == Profile.TUTOR) {
            when {
                tutorId == null -> errors += FieldError("tutorId", "REQUIRED", "Perfil TUTOR exige o tutor vinculado.")
                tutorCompanyId == null -> errors += FieldError("tutorId", "NOT_FOUND", "Tutor inexistente.", tutorId.toString())
                companyIds.size == 1 && tutorCompanyId !in companyIds -> errors += FieldError("tutorId", "COMPANY_MISMATCH", "O tutor deve ser da mesma empresa do vínculo.")
            }
        } else if (tutorId != null) {
            errors += FieldError("tutorId", "NOT_ALLOWED", "Só o perfil TUTOR tem tutor vinculado.")
        }
        return errors
    }
}

/** Política de senha (contratos A5): mínimo de 10 caracteres, com letras e números. */
object PasswordPolicy {
    const val MIN_LENGTH = 10

    fun violations(password: String?): List<String> {
        val pwd = password ?: return listOf("Informe a nova senha.")
        val errors = ArrayList<String>()
        if (pwd.length < MIN_LENGTH) errors += "A senha deve ter pelo menos $MIN_LENGTH caracteres."
        if (pwd.none { it.isLetter() }) errors += "A senha deve conter letras."
        if (pwd.none { it.isDigit() }) errors += "A senha deve conter números."
        return errors
    }
}

/** Bloqueio após 5 falhas seguidas por 15 minutos (ADR-006). */
object LockoutPolicy {
    const val MAX_FAILURES = 5
    val LOCK_DURATION: Duration = Duration.ofMinutes(15)

    fun isLocked(lockedUntil: Instant?, now: Instant): Boolean = lockedUntil != null && lockedUntil.isAfter(now)

    /** Contagem após mais uma falha: zera quando o bloqueio é acionado. */
    fun failuresAfter(current: Int): Int = if (current + 1 >= MAX_FAILURES) 0 else current + 1
    fun triggersLock(current: Int): Boolean = current + 1 >= MAX_FAILURES

    /** Quanto do histórico de falhas de e-mail inexistente entra na simulação (o contador de uma conta real não expira). */
    val UNKNOWN_EMAIL_HISTORY: Duration = Duration.ofHours(24)

    /**
     * Bloqueio simulado para e-mail sem conta, com a MESMA regra de uma conta real, para a resposta não revelar se o
     * e-mail existe (revisão de segurança, achado 2b). Reproduz o contador: falhas durante o bloqueio não contam; ao
     * acionar, o contador zera e `lockedUntil` = instante da falha + 15 min (fixo, igual nas tentativas seguintes).
     *
     * @param failures instantes das falhas já gravadas (a atual inclusive), em ordem crescente
     * @return fim do bloqueio vigente em [now], ou `null` se não está bloqueado
     */
    fun simulatedLock(failures: List<Instant>, now: Instant): Instant? {
        var count = 0
        var lockedUntil: Instant? = null
        for (at in failures) {
            if (lockedUntil != null) {
                if (at.isBefore(lockedUntil)) continue
                lockedUntil = null
            }
            count++
            if (count >= MAX_FAILURES) {
                count = 0
                lockedUntil = at.plus(LOCK_DURATION).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
            }
        }
        return lockedUntil?.takeIf { it.isAfter(now) }
    }
}

/** Limites da autenticação por IP e por e-mail (ADR-021). Os valores valem por instância e por janela deslizante. */
object AuthRateLimit {
    /** Falhas de login vindas do mesmo IP (hash) que bloqueiam novas tentativas, em qualquer conta. */
    const val MAX_LOGIN_FAILURES_PER_IP = 20
    val LOGIN_WINDOW: Duration = Duration.ofMinutes(15)

    /** Pedidos de recuperação de senha por IP e por e-mail na janela. Acima do limite por e-mail o pedido é ignorado em silêncio. */
    const val MAX_FORGOT_PER_IP = 10
    const val MAX_FORGOT_PER_EMAIL = 3
    val FORGOT_WINDOW: Duration = Duration.ofHours(1)

    fun loginBlocked(failuresFromIp: Int): Boolean = failuresFromIp >= MAX_LOGIN_FAILURES_PER_IP
    fun forgotBlockedByIp(requestsFromIp: Int): Boolean = requestsFromIp >= MAX_FORGOT_PER_IP
    fun forgotIgnoredForEmail(requestsForEmail: Int): Boolean = requestsForEmail >= MAX_FORGOT_PER_EMAIL
}
