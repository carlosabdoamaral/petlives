package com.carlosamaral.petlives.shared.integration

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/*
 * Portas de integração entre módulos (ADR-020).
 *
 * Cada interface tem um módulo dono da implementação e módulos que a chamam. Quem chama injeta
 * ObjectProvider<Porta> (uma implementação) ou List<Porta> (várias) e funciona sem implementação
 * presente: assim os módulos são construídos e testados em paralelo, cada um no seu worktree.
 * Os tipos aqui só carregam fatos; nenhuma regra clínica mora neste arquivo (regra de ouro 6).
 */

// ---------------------------------------------------------------- Alertas (implementa: alerts)

/** Fato clínico gravado. Enviado na mesma transação, depois do INSERT, pelo módulo dono do registro. */
sealed interface ClinicalRecordSaved {
    val recordId: UUID
    /** Versão substituída quando o registro é uma correção (alertas da versão anterior são resolvidos pelo sistema). */
    val previousVersionId: UUID?

    /** clinical: aferição (E4, R1, sync). O motor lê a aferição na tabela `measurement`. */
    data class Measurement(override val recordId: UUID, override val previousVersionId: UUID?) : ClinicalRecordSaved

    /** clinical: atendimento finalizado (regras COMPOSITE de atendimento). */
    data class EncounterFinished(override val recordId: UUID) : ClinicalRecordSaved {
        override val previousVersionId: UUID? = null
    }

    /**
     * environment: avaliação ambiental (M1, R6). Leva os fatos já calculados porque o motor não lê as tabelas
     * do módulo environment (AMB-IDX-01 usa `indexScore`; AMB-CRIT-01 usa `ratingsByItemCode`).
     */
    data class EnvironmentAssessment(
        override val recordId: UUID,
        override val previousVersionId: UUID?,
        val addressId: UUID,
        val indexScore: BigDecimal?,
        /** código do item do checklist → ADEQUATE | PARTIAL | INADEQUATE | NOT_APPLICABLE */
        val ratingsByItemCode: Map<String, String>,
    ) : ClinicalRecordSaved

    /** health, reproduction, nutrition: registros que fecham ou reabrem alertas SCHEDULE do mesmo sujeito. */
    data class ScheduleSubjectChanged(
        override val recordId: UUID,
        override val previousVersionId: UUID?,
        val event: ScheduleEvent,
        val subjectId: UUID,
    ) : ClinicalRecordSaved
}

interface AlertEvaluationPort {
    /**
     * Avalia as regras aplicáveis ao fato e grava os alertas (deduplicados por `dedup_key`, ADR-014).
     * Devolve os `AlertDto` gerados (objetos do módulo alerts, serializados pelo Jackson como estão)
     * para respostas como `MeasurementCreatedResponse.alerts` e `EnvironmentAssessmentDto.alerts`.
     */
    fun onRecordSaved(event: ClinicalRecordSaved): List<Any>

    /** `AlertDto` ativos (OPEN, ACKNOWLEDGED) ligados ao registro, para montar DTOs de leitura. */
    fun activeAlertsForRecord(entity: String, recordId: UUID): List<Any>
}

/** Eventos das regras SCHEDULE, iguais a `alert_rule.params.event` na semente. */
enum class ScheduleEvent { VACCINE_NEXT_DOSE_DUE, EXPECTED_PARTURITION, FEEDING_OCCURRENCE }

/**
 * Sujeito com prazo, fornecido pelo módulo dono dos dados (health: vacinas; reproduction: partos previstos;
 * nutrition: ocorrências do plano alimentar). O job de alertas cruza os candidatos com as regras SCHEDULE.
 */
data class ScheduleCandidate(
    val event: ScheduleEvent,
    /** id estável do sujeito: vaccination (última dose), reproductive_event de origem, feeding_plan_item. */
    val subjectId: UUID,
    val animalId: UUID,
    val addressId: UUID,
    /** data devida (vacina, parto) ou nulo quando o prazo é um instante (`scheduledAt`). */
    val dueDate: LocalDate?,
    /** instante previsto (ocorrência do plano alimentar); entra no `dedup_key` `S:<regra>:<sujeito>:<scheduledAt>`. */
    val scheduledAt: Instant?,
    /** já resolvido pelo dono (ex.: vacina aplicada, parto registrado, execução marcada): fecha alertas ativos. */
    val satisfied: Boolean,
    /**
     * Valores que as regras referenciam por `daysBeforeSource`/`daysAfterSource`, com a mesma chave da semente
     * (ex.: "species.vaccineAlertLeadDays" → 15, "gestation.alertDaysBefore" → 7, "gestation.overdueAfterDays" → 5).
     */
    val sourceValues: Map<String, Number>,
    /** contexto exibido e gravado em `alert.context` (ex.: doseLabel, vaccineName, foodName). */
    val context: Map<String, Any?>,
    val vaccinationId: UUID? = null,
    val reproductiveEventId: UUID? = null,
    val feedingPlanItemId: UUID? = null,
)

interface ScheduleCandidateSource {
    val event: ScheduleEvent

    /** Candidatos com prazo até `horizonEnd` (e os vencidos ainda abertos), em toda a base: o job roda como sistema. */
    fun candidates(asOf: Instant, horizonEnd: LocalDate): List<ScheduleCandidate>
}

// ---------------------------------------------------------------- Conflitos (implementa: sync)

interface SyncConflictRecorder {
    /**
     * Correção de uma versão que já tinha correção (contratos §7 e §9.2): o módulo clínico grava a nova versão,
     * marca `divergent_correction=true` nas concorrentes e chama esta porta, que cria o `sync_conflict`
     * `DIVERGENT_CORRECTION`. Devolve o id do conflito.
     */
    fun recordDivergentCorrection(
        entity: String,
        baseVersionId: UUID,
        competingRecordIds: List<UUID>,
        addressId: UUID,
        clientUserId: UUID,
        serverUserId: UUID?,
        syncOperationId: UUID?,
    ): UUID
}

/**
 * Aplica `CHOOSE_VERSION` de um conflito `DIVERGENT_CORRECTION` (S3). Implementa o módulo dono da entidade
 * clínica; o sync localiza o handler por `entity`.
 */
interface DivergentCorrectionResolver {
    val entity: String

    /** Marca `rejected_by_conflict_id` nas versões não escolhidas e zera `divergent_correction` na escolhida. */
    fun chooseVersion(conflictId: UUID, chosenVersionId: UUID, competingRecordIds: List<UUID>)
}

// ---------------------------------------------------------------- Sync push e pull (framework: sync)

enum class SyncOp { UPSERT, DELETE }

enum class SyncStatus { APPLIED, DUPLICATE, CONFLICT, REJECTED }

/** Operação de Y2 já autenticada; o framework cuida de idempotência, ordem e transação por operação. */
data class SyncOperationCommand(
    val syncOperationId: UUID,
    val entity: String,
    val op: SyncOp,
    val id: UUID,
    val baseVersion: Long?,
    val changedFields: List<String>?,
    /** payload do aparelho como árvore Jackson (mesmo formato do Create/Patch request da entidade). */
    val payload: tools.jackson.databind.JsonNode,
    val eventAt: Instant?,
    val recordedAt: Instant,
    val recordedOffline: Boolean,
    val deviceId: String,
)

data class SyncConflictInfo(val conflictId: UUID, val field: String?, val kind: String, val serverValue: Any?)

data class SyncApplyResult(
    val status: SyncStatus,
    val version: Long?,
    val conflicts: List<SyncConflictInfo> = emptyList(),
    /** `AlertDto` gerados (aferições). */
    val alerts: List<Any> = emptyList(),
)

/**
 * Aplica uma operação de push de uma entidade (contratos §9.2). Implementa o módulo dono da entidade.
 * Erros de negócio saem como ProblemException (o framework converte em REJECTED com o mesmo Problem da web).
 */
interface SyncEntityHandler {
    /** valor de `SyncEntity` (ex.: "measurement", "feeding_execution"). */
    val entity: String

    fun apply(command: SyncOperationCommand): SyncApplyResult
}

/** Linha devolvida por Y3: `data` é o DTO de leitura da entidade já na variante do perfil (§2), ou nulo em DELETE. */
data class SyncChangeRow(val entity: String, val id: UUID, val op: SyncOp, val serverSeq: Long, val version: Long, val data: Any?)

/**
 * Fonte de pull de uma entidade sincronizável. Implementa o módulo dono da tabela. O framework chama todas as fontes
 * permitidas ao perfil, junta por `server_seq` e corta em `limit` (ADR-012: só linhas com
 * `server_txid < pg_snapshot_xmin(pg_current_snapshot())`, condição que a fonte aplica no SQL).
 */
interface SyncPullSource {
    /** valor de `PullEntity`. */
    val entity: String

    /** Até `limit` linhas com `server_seq > cursor`, em ordem de `server_seq`, dentro do escopo do usuário atual. */
    fun changesSince(cursor: Long, limit: Int): List<SyncChangeRow>
}
