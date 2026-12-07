package com.carlosamaral.petlives.organization.adapter.persistence

import com.carlosamaral.petlives.organization.application.AddressDto
import com.carlosamaral.petlives.organization.application.AddressSpecs
import com.carlosamaral.petlives.organization.application.CompanyDto
import com.carlosamaral.petlives.organization.application.CompanySpecs
import com.carlosamaral.petlives.organization.application.CompanySummaryDto
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.persistence.CadastroRow
import com.carlosamaral.petlives.shared.persistence.KeysetPaginator
import com.carlosamaral.petlives.shared.persistence.LwwPatcher
import com.carlosamaral.petlives.shared.persistence.SortSpec
import com.carlosamaral.petlives.shared.persistence.escapeLike
import com.carlosamaral.petlives.shared.persistence.uuid
import com.carlosamaral.petlives.shared.security.ScopeService
import java.math.BigDecimal
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/** Consultas de empresa e endereço (administração e filtros "Local" do portal). */
@Component
class OrganizationReader(
    private val jdbc: JdbcClient,
    private val paginator: KeysetPaginator,
    private val lww: LwwPatcher,
    private val scope: ScopeService,
) {
    private val companySorts = listOf(
        SortSpec("legalName", "lower(a.legal_name)"),
        SortSpec("-createdAt", "a.created_at", desc = true, sqlType = "timestamptz"),
    )
    private val addressSorts = listOf(
        SortSpec("name", "lower(a.name)"),
        SortSpec("-createdAt", "a.created_at", desc = true, sqlType = "timestamptz"),
    )
    private val companyCols = "a.id, a.version, " + CompanySpecs.fields.joinToString(", ") { "a.${it.column}" }
    private val addressCols = "a.id, a.version, " + AddressSpecs.fields.joinToString(", ") { "a.${it.column}" }

    fun companyOf(row: CadastroRow, addresses: List<AddressDto>? = null): CompanyDto {
        val v = row.values
        return CompanyDto(
            row.id, v["legalName"] as String, v["tradeName"] as String?, v["documentType"] as String?, v["documentNumber"] as String?,
            v["contactEmail"] as String?, v["contactPhone"] as String?, v["status"] as String, row.version, addresses,
        )
    }

    fun addressOf(row: CadastroRow): AddressDto {
        val v = row.values
        return AddressDto(
            row.id, v["companyId"] as UUID, v["name"] as String, v["type"] as String, v["street"] as String?, v["number"] as String?,
            v["complement"] as String?, v["district"] as String?, v["city"] as String, v["state"] as String, v["country"] as String,
            v["postalCode"] as String?, v["latitude"] as BigDecimal?, v["longitude"] as BigDecimal?, v["status"] as String, row.version,
        )
    }

    fun loadCompany(id: UUID): CadastroRow? = lww.load("company", id, CompanySpecs.fields)
    fun loadAddress(id: UUID): CadastroRow? = lww.load("address", id, AddressSpecs.fields)

    fun company(id: UUID, withAddresses: Boolean): CompanyDto? {
        val row = loadCompany(id) ?: return null
        val addresses = if (withAddresses) addressesOfCompany(id) else null
        return companyOf(row, addresses)
    }

    fun addressesOfCompany(companyId: UUID): List<AddressDto> =
        jdbc.sql("SELECT $addressCols FROM address a WHERE a.company_id = :c AND a.deleted_at IS NULL ORDER BY lower(a.name), a.id")
            .param("c", companyId).query { rs, _ -> addressOf(rowOf(rs, AddressSpecs.fields)) }.list()

    private fun rowOf(rs: java.sql.ResultSet, specs: List<com.carlosamaral.petlives.shared.persistence.FieldSpec>) =
        CadastroRow(rs.uuid("id"), rs.getLong("version"), emptyMap(), lww.readValues(rs, specs), false)

    // ---------------------------------------------------------------- administração (G)

    fun adminCompanies(q: String?, status: String?, request: PageRequest): Page<CompanyDto> {
        val where = StringBuilder("WHERE a.deleted_at IS NULL")
        val params = LinkedHashMap<String, Any?>()
        q?.takeIf { it.isNotBlank() }?.let {
            where.append(" AND (lower(a.legal_name) LIKE :q ESCAPE '\\' OR lower(COALESCE(a.trade_name, '')) LIKE :q ESCAPE '\\' OR COALESCE(a.document_number, '') LIKE :q ESCAPE '\\')")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        status?.let { where.append(" AND a.status = :status"); params["status"] = it }
        return paginator.page(companyCols, "FROM company a $where", params, companySorts, request) { rs, _ -> companyOf(rowOf(rs, CompanySpecs.fields)) }
    }

    fun adminAddresses(companyId: UUID?, q: String?, type: String?, status: String?, request: PageRequest): Page<AddressDto> {
        val where = StringBuilder("WHERE a.deleted_at IS NULL")
        val params = LinkedHashMap<String, Any?>()
        companyId?.let { where.append(" AND a.company_id = :companyId"); params["companyId"] = it }
        addressSearch(q, where, params)
        type?.let { where.append(" AND a.type = :type"); params["type"] = it }
        status?.let { where.append(" AND a.status = :status"); params["status"] = it }
        return paginator.page(addressCols, "FROM address a $where", params, addressSorts, request) { rs, _ -> addressOf(rowOf(rs, AddressSpecs.fields)) }
    }

    private fun addressSearch(q: String?, where: StringBuilder, params: MutableMap<String, Any?>) {
        q?.takeIf { it.isNotBlank() }?.let {
            where.append(" AND (lower(a.name) LIKE :q ESCAPE '\\' OR lower(a.city) LIKE :q ESCAPE '\\')")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
    }

    // ---------------------------------------------------------------- portal (S-COMPANY / S-ADDR)

    /** W1: empresas do escopo do usuário. */
    fun scopedCompanies(q: String?, request: PageRequest): Page<CompanySummaryDto> {
        val filter = scope.companyFilter("a.id")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${filter.sql}")
        val params = LinkedHashMap<String, Any?>(filter.params)
        q?.takeIf { it.isNotBlank() }?.let {
            where.append(" AND (lower(a.legal_name) LIKE :q ESCAPE '\\' OR lower(COALESCE(a.trade_name, '')) LIKE :q ESCAPE '\\')")
            params["q"] = "%" + escapeLike(it.trim().lowercase()) + "%"
        }
        return paginator.page("a.id, a.legal_name, a.trade_name", "FROM company a $where", params, companySorts.take(1), request) { rs, _ ->
            CompanySummaryDto(rs.uuid("id"), rs.getString("legal_name"), rs.getString("trade_name"))
        }
    }

    /** W2: endereços do escopo (interseção empresa ∩ endereço), com filtro opcional por empresa. */
    fun scopedAddresses(companyId: UUID?, q: String?, request: PageRequest): Page<AddressDto> {
        val filter = scope.addressFilter("a.id")
        val where = StringBuilder("WHERE a.deleted_at IS NULL AND ${filter.sql}")
        val params = LinkedHashMap<String, Any?>(filter.params)
        companyId?.let { where.append(" AND a.company_id = :companyId"); params["companyId"] = it }
        addressSearch(q, where, params)
        return paginator.page(addressCols, "FROM address a $where", params, addressSorts.take(1), request) { rs, _ -> addressOf(rowOf(rs, AddressSpecs.fields)) }
    }

    // ---------------------------------------------------------------- regras de integridade

    fun hasActiveAddresses(companyId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM address WHERE company_id = :c AND deleted_at IS NULL AND status = 'ACTIVE')").param("c", companyId).query(Boolean::class.java).single()

    fun hasActiveAnimals(addressId: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM animal WHERE address_id = :a AND deleted_at IS NULL AND status = 'ACTIVE')").param("a", addressId).query(Boolean::class.java).single()

    fun companyExists(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM company WHERE id = :id AND deleted_at IS NULL)").param("id", id).query(Boolean::class.java).single()

    fun documentTaken(type: String, number: String, exceptId: UUID?): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM company WHERE document_type = :t AND document_number = :n AND deleted_at IS NULL AND (CAST(:x AS uuid) IS NULL OR id <> CAST(:x AS uuid)))")
            .param("t", type).param("n", number).param("x", exceptId?.toString()).query(Boolean::class.java).single()
}
