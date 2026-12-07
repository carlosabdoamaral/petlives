package com.carlosamaral.petlives.shared.persistence

import java.math.BigDecimal
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** Leitura tipada de ResultSet (o driver do PostgreSQL lê timestamptz como OffsetDateTime, não Instant). */
fun ResultSet.uuid(column: String): UUID = getObject(column, UUID::class.java)
fun ResultSet.uuidOrNull(column: String): UUID? = getObject(column, UUID::class.java)
fun ResultSet.instant(column: String): Instant = getObject(column, OffsetDateTime::class.java).toInstant()
fun ResultSet.instantOrNull(column: String): Instant? = getObject(column, OffsetDateTime::class.java)?.toInstant()
fun ResultSet.localDateOrNull(column: String): LocalDate? = getObject(column, LocalDate::class.java)
fun ResultSet.stringOrNull(column: String): String? = getString(column)
fun ResultSet.decimalOrNull(column: String): BigDecimal? = getBigDecimal(column)
fun ResultSet.intOrNull(column: String): Int? = getInt(column).takeUnless { wasNull() }
fun ResultSet.longOrNull(column: String): Long? = getLong(column).takeUnless { wasNull() }
fun ResultSet.boolOrNull(column: String): Boolean? = getBoolean(column).takeUnless { wasNull() }

/** Parâmetro de timestamptz para o driver. */
fun Instant.sql(): OffsetDateTime = OffsetDateTime.ofInstant(this, ZoneOffset.UTC)

/** Escapa `%`, `_` e `\` para uso em `LIKE ... ESCAPE '\'`. */
fun escapeLike(text: String): String = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
