package com.carlosamaral.petlives.registry.adapter.persistence

import com.carlosamaral.petlives.registry.application.AnimalIdentifierDto
import com.carlosamaral.petlives.registry.application.AlertCountsDto
import com.carlosamaral.petlives.registry.application.AnimalRefDto
import com.carlosamaral.petlives.registry.application.BreedRefDto
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.escapeLike
import com.carlosamaral.petlives.shared.persistence.instant
import com.carlosamaral.petlives.shared.persistence.instantOrNull
import com.carlosamaral.petlives.shared.persistence.localDateOrNull
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.persistence.uuidOrNull
import com.carlosamaral.petlives.shared.security.ScopeService
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Linha de animal com as referências já resolvidas (espécie, raça, endereço, tutor, pelagem). */
class AnimalRow(
    val id: UUID, val version: Long, val name: String, val speciesId: UUID, val speciesCode: String, val speciesName: String,
    val breedKind: String, val breedId: UUID?, val breedName: String?, val sex: String, val birthDate: LocalDate?, val birthDateEstimated: Boolean,
    val addressId: UUID, val addressName: String, val companyId: UUID,
    val tutorId: UUID?, val tutorName: String?, val tutorPhone: String?, val tutorEmail: String?,
    val status: String, val validatedAt: Instant?, val validatedBy: UUID?, val validated: Boolean,
    val coatColorId: UUID?, val coatColorCode: String?, val coatColorName: String?, val coatPattern: String?, val hairType: String?, val markingsDescription: String?,
    val motherId: UUID?, val fatherId: UUID?, val motherExternalName: String?, val motherExternalRegistry: String?,
    val fatherExternalName: String?, val fatherExternalRegistry: String?, val createdAt: Instant, val updatedAt: Instant,
)

data class AnimalFilter(
    val addressId: UUID?, val speciesId: UUID?, val tutorId: UUID?, val status: String, val hasActiveAlerts: Boolean?, val q: String?,
    /** ADMIN/VET podem buscar por nome de tutor; OBSERVER e TUTOR não. */
    val searchTutorName: Boolean,
)

@Component
class AnimalReader(private val jdbc: JdbcClient, private val paginator: KeysetPaginator, private val scope: ScopeService) {

    private val sorts = listOf(
        SortSpec("name", "lower(a.name)"),
        SortSpec("-updatedAt", "a.updated_at", desc = true, sqlType = "timestamptz"),
    )

    private val select = """
        a.id, a.version, a.name, a.species_id, sp.code AS sp_code, sp.name AS sp_name, a.breed_kind, a.breed_id, b.name AS breed_name,
        a.sex, a.birth_date, a.birth_date_estimated, a.address_id, ad.name AS address_name, ad.company_id AS address_company_id,
        a.tutor_id, t.name AS t_name, t.phone AS t_phone, t.email AS t_email, a.status, a.validated_at, a.validated_by,
        (a.validated_at IS NOT NULL OR cu.profile IS DISTINCT FROM 'TUTOR') AS validated,
        a.coat_color_id, cc.code AS cc_code, cc.name AS cc_name, a.coat_pattern, a.hair_type, a.markings_description,
        a.mother_id, a.father_id, a.mother_external_name, a.mother_external_registry, a.father_external_name, a.father_external_registry,
        a.created_at, a.updated_at
    """.trimIndent()

    private val joins = """
        FROM animal a JOIN species sp ON sp.id = a.species_id LEFT JOIN breed b ON b.id = a.breed_id JOIN address ad ON ad.id = a.address_id
        LEFT JOIN tutor t ON t.id = a.tutor_id LEFT JOIN coat_color cc ON cc.id = a.coat_color_id LEFT JOIN app_user cu ON cu.id = a.created_by
    """.trimIndent()

    private fun map(rs: java.sql.ResultSet) = AnimalRow(
        rs.uuid("id"), rs.getLong("version"), rs.getString("name"), rs.uuid("species_id"), rs.getString("sp_code"), rs.getString("sp_name"),
        rs.getString("breed_kind"), rs.uuidOrNull("breed_id"), rs.getString("breed_name"), rs.getString("sex"), rs.localDateOrNull("birth_date"),
        rs.getBoolean("birth_date_estimated"), rs.uuid("address_id"), rs.getString("address_name"), rs.uuid("address_company_id"),
        rs.uuidOrNull("tutor_id"), rs.getString("t_name"), rs.getString("t_phone"), rs.getString("t_email"),
        rs.getString("status"), rs.instantOrNull("validated_at"), rs.uuidOrNull("validated_by"), rs.getBoolean("validated"),
        rs.uuidOrNull("coat_color_id"), rs.getString("cc_code"), rs.getString("cc_name"), rs.getString("coat_pattern"), rs.getString("hair_type"),
        rs.getString("markings_description"), rs.uuidOrNull("mother_id"), rs.uuidOrNull("father_id"),
        rs.getString("mother_external_name"), rs.getString("mother_external_registry"), rs.getString("father_external_name"),
        rs.getString("father_external_registry"), rs.instant("created_at"), rs.instant("updated_at"),
    )

    /** N1: lista com S-TUTOR aplicado no SQL. */
    fun page(filter: AnimalFilter, request: PageRequest): Page<AnimalRow> {
        val scoped = scope.animalFilter("a")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${scoped.sql}")
        val params = LinkedHashMap<String, Any?>(scoped.params)
        filter.addressId?.let { where.append(" AND a.address_id = :addressId"); params["addressId"] = it }
        filter.speciesId?.let { where.append(" AND a.species_id = :speciesId"); params["speciesId"] = it }
        filter.tutorId?.let { where.append(" AND a.tutor_id = :tutorId"); params["tutorId"] = it }
        where.append(" AND a.status = :status"); params["status"] = filter.status
        // Alertas ativos (OPEN, ACKNOWLEDGED) do animal. TUTOR nunca vê alertas (contratos §2.3): "com alerta" não casa nada.
        filter.hasActiveAlerts?.let { has ->
            val exists = "EXISTS (SELECT 1 FROM alert al WHERE al.animal_id = a.id AND al.state IN ('OPEN', 'ACKNOWLEDGED'))"
            if (scope.isTutor()) { if (has) where.append(" AND FALSE") } else where.append(if (has) " AND $exists" else " AND NOT $exists")
        }
        filter.q?.takeIf { it.isNotBlank() }?.let {
            val tutorClause = if (filter.searchTutorName) " OR lower(COALESCE(t.name, '')) LIKE :q ESCAPE '\\'" else ""
            where.append(
                " AND (lower(a.name) LIKE :q ESCAPE '\\'$tutorClause OR EXISTS (SELECT 1 FROM animal_identifier i " +
                    "WHERE i.animal_id = a.id AND i.deleted_at IS NULL AND lower(i.value) LIKE :q ESCAPE '\\'))",
            )
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        return paginator.page(select, "$joins $where", params, sorts, request) { rs, _ -> map(rs) }
    }

    /** Animal visível (S-TUTOR) ou `null`. */
    fun find(id: UUID): AnimalRow? {
        val scoped = scope.animalFilter("a")
        return jdbc.sql("SELECT $select $joins WHERE a.id = :id AND a.deleted_at IS NULL AND ${scoped.sql}")
            .param("id", id).params(scoped.params).query { rs, _ -> map(rs) }.optional().orElse(null)
    }

    /** Alertas ativos por severidade, em lote (`AnimalSummary.activeAlerts`). TUTOR recebe zeros: não tem acesso a alertas. */
    fun activeAlertCounts(ids: Collection<UUID>): Map<UUID, AlertCountsDto> {
        if (ids.isEmpty() || scope.isTutor()) return emptyMap()
        val raw = jdbc.sql(
            "SELECT animal_id, severity, count(*) AS n FROM alert WHERE animal_id IN (:ids) AND state IN ('OPEN', 'ACKNOWLEDGED') GROUP BY animal_id, severity",
        ).param("ids", ids.toSet()).query { rs, _ -> Triple(rs.uuid("animal_id"), rs.getString("severity"), rs.getInt("n")) }.list()
        return raw.groupBy { it.first }.mapValues { (_, rows) ->
            fun n(s: String) = rows.firstOrNull { it.second == s }?.third ?: 0
            AlertCountsDto(critical = n("CRITICAL"), warning = n("WARNING"), info = n("INFO"))
        }
    }

    /** Animais pelo id, sem filtro de escopo (o chamador decide o que expor). */
    fun findUnscoped(ids: Collection<UUID>): List<AnimalRow> =
        if (ids.isEmpty()) emptyList()
        else jdbc.sql("SELECT $select $joins WHERE a.id IN (:ids) AND a.deleted_at IS NULL").param("ids", ids.toSet()).query { rs, _ -> map(rs) }.list()

    fun identifiers(animalId: UUID): List<AnimalIdentifierDto> =
        jdbc.sql("SELECT id, type, value, applied_at, status FROM animal_identifier WHERE animal_id = :a AND deleted_at IS NULL ORDER BY created_at, id")
            .param("a", animalId).query { rs, _ ->
                AnimalIdentifierDto(rs.uuid("id"), rs.getString("type"), rs.getString("value"), rs.localDateOrNull("applied_at"), rs.getString("status"))
            }.list()

    fun breedOrigins(animalId: UUID): List<BreedRefDto> =
        jdbc.sql("SELECT b.id, b.name FROM animal_breed_origin o JOIN breed b ON b.id = o.breed_id WHERE o.animal_id = :a AND o.deleted_at IS NULL ORDER BY b.name, b.id")
            .param("a", animalId).query { rs, _ -> BreedRefDto(rs.uuid("id"), rs.getString("name")) }.list()

    fun refs(ids: Collection<UUID>): Map<UUID, AnimalRefDto> =
        if (ids.isEmpty()) emptyMap()
        else jdbc.sql("SELECT a.id, a.name, sp.code, sp.name AS sp_name FROM animal a JOIN species sp ON sp.id = a.species_id WHERE a.id IN (:ids)")
            .param("ids", ids.toSet()).query { rs, _ -> AnimalRefDto(rs.uuid("id"), rs.getString("name"), rs.getString("code"), rs.getString("sp_name")) }.list()
            .associateBy { it.id }

    /** Campos ANIMAL ativos de `completeness_field`: (code, fieldPath, label, weight). */
    fun completenessFields(): List<CompletenessField> =
        jdbc.sql("SELECT code, field_path, label, weight FROM completeness_field WHERE entity = 'ANIMAL' AND active ORDER BY code")
            .query { rs, _ -> CompletenessField(rs.getString("code"), rs.getString("field_path"), rs.getString("label"), rs.getInt("weight")) }.list()

    /** Filhos diretos no escopo (N10). */
    fun offspring(animalId: UUID): List<AnimalRefDto> {
        val scoped = scope.animalFilter("a")
        return jdbc.sql(
            "SELECT a.id, a.name, sp.code, sp.name AS sp_name FROM animal a JOIN species sp ON sp.id = a.species_id " +
                "WHERE a.deleted_at IS NULL AND (a.mother_id = :id OR a.father_id = :id) AND ${scoped.sql} ORDER BY lower(a.name), a.id",
        ).param("id", animalId).params(scoped.params).query { rs, _ ->
            AnimalRefDto(rs.uuid("id"), rs.getString("name"), rs.getString("code"), rs.getString("sp_name"))
        }.list()
    }
}

data class CompletenessField(val code: String, val fieldPath: String, val label: String, val weight: Int)
