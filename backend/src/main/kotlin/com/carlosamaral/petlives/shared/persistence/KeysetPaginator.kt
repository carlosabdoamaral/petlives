package com.carlosamaral.petlives.shared.persistence

import com.carlosamaral.petlives.shared.domain.CursorCodec
import com.carlosamaral.petlives.shared.domain.CursorKey
import com.carlosamaral.petlives.shared.domain.InvalidCursorException
import com.carlosamaral.petlives.shared.domain.Page
import com.carlosamaral.petlives.shared.domain.PageRequest
import com.carlosamaral.petlives.shared.domain.FieldError
import com.carlosamaral.petlives.shared.domain.Problems
import java.sql.ResultSet
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component

/**
 * Critério de ordenação declarado por rota. `expr` precisa ser uma expressão SQL NÃO nula (use COALESCE) e estável;
 * o desempate é sempre o id (UUID). `sqlType` é o tipo usado para devolver o valor do cursor ao SQL (`text`, `timestamptz`, `bigint`).
 */
data class SortSpec(val key: String, val expr: String, val desc: Boolean = false, val sqlType: String = "text")

/**
 * Paginação por cursor opaco (ADR-008) por chave composta `(ordenação, id)` — sem OFFSET.
 *
 * @param select colunas a selecionar (sem a palavra SELECT)
 * @param from `FROM ... WHERE <filtros>`; DEVE terminar com uma cláusula WHERE (use `WHERE TRUE` se não houver filtro)
 * @param idExpr expressão do id usada no desempate; [idType] = `uuid` (padrão) ou `bigint`
 */
@Component
class KeysetPaginator(private val jdbc: JdbcClient) {

    fun <T> page(
        select: String,
        from: String,
        params: Map<String, Any?>,
        sorts: List<SortSpec>,
        request: PageRequest,
        idExpr: String = "a.id",
        idType: String = "uuid",
        mapper: RowMapper<T>,
    ): Page<T> {
        val sort = pickSort(sorts, request.sort)
        val cmp = if (sort.desc) "<" else ">"
        val dir = if (sort.desc) "DESC" else "ASC"
        val all = HashMap<String, Any?>(params)

        val countSql = "SELECT count(*) $from"
        val total = jdbc.sql(countSql).params(all).query(Long::class.java).single()

        var keyset = ""
        if (request.cursor != null) {
            val key = try {
                CursorCodec.decode(request.cursor)
            } catch (e: InvalidCursorException) {
                throw Problems.validation(listOf(FieldError("cursor", "INVALID_FORMAT", "Cursor inválido.")))
            }
            if (key.sort != sort.key || key.value == null) {
                throw Problems.validation(listOf(FieldError("cursor", "INVALID_FORMAT", "Cursor não corresponde à ordenação pedida.")))
            }
            val id: Any = try {
                if (idType == "uuid") java.util.UUID.fromString(key.id) else key.id.toLong()
            } catch (e: IllegalArgumentException) {
                throw Problems.validation(listOf(FieldError("cursor", "INVALID_FORMAT", "Cursor inválido.")))
            }
            all["_cursorValue"] = key.value
            all["_cursorId"] = id
            keyset = " AND (${sort.expr}, $idExpr) $cmp (CAST(:_cursorValue AS ${sort.sqlType}), CAST(:_cursorId AS $idType))"
        }
        all["_limit"] = request.limit + 1

        val sql = "SELECT $select, CAST(${sort.expr} AS text) AS _cursor_value, CAST($idExpr AS text) AS _cursor_id " +
            "$from$keyset ORDER BY ${sort.expr} $dir, $idExpr $dir LIMIT :_limit"

        class Row(val item: T, val value: String, val id: String)

        val rows = jdbc.sql(sql).params(all).query { rs: ResultSet, i: Int ->
            Row(mapper.mapRow(rs, i)!!, rs.getString("_cursor_value"), rs.getString("_cursor_id"))
        }.list()

        val hasMore = rows.size > request.limit
        val page = if (hasMore) rows.take(request.limit) else rows
        val next = if (hasMore) page.last().let { CursorCodec.encode(CursorKey(sort.key, it.value, it.id)) } else null
        return Page(page.map { it.item }, next, total)
    }

    private fun pickSort(sorts: List<SortSpec>, requested: String?): SortSpec {
        if (requested == null) return sorts.first()
        return sorts.firstOrNull { it.key == requested }
            ?: throw Problems.validation(
                listOf(FieldError("sort", "INVALID_FORMAT", "Ordenação inválida. Valores aceitos: ${sorts.joinToString { it.key }}.", requested)),
            )
    }
}
