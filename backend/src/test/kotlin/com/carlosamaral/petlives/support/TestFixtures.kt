package com.carlosamaral.petlives.support

import com.carlosamaral.petlives.shared.domain.Profile
import com.carlosamaral.petlives.shared.domain.Uuid7
import com.carlosamaral.petlives.shared.security.JwtService
import com.carlosamaral.petlives.shared.security.Pseudonymizer
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.crypto.password.PasswordEncoder

/** Usuário de teste com token de acesso real (emitido pelo [JwtService]). */
data class TestUser(val id: UUID, val email: String, val password: String, val profile: Profile, val token: String, val tutorId: UUID? = null, val sessionId: UUID? = null)

/**
 * Construtores de dados para os testes de integração. Os testes compartilham um único banco e NÃO fazem truncate:
 * todo dado criado aqui é único (e-mail, documento, microchip), então as classes de teste são independentes entre si.
 * Insere direto no SQL (não passa pela API) para montar cenários rápidos.
 */
class TestFixtures(private val jdbc: JdbcClient, private val encoder: PasswordEncoder, private val jwt: JwtService) {
    val password = "SenhaForte123"
    private val counter = AtomicLong(System.nanoTime() % 1_000_000)
    private val hash: String by lazy { encoder.encode(password)!! }

    fun next(): Long = counter.incrementAndGet()

    /** Endereço 10.x.y.z único por chamada, para isolar o limite de taxa por IP entre testes. */
    fun freshIp(): String {
        val n = next()
        return "10.${(n shr 16) and 0xFF}.${(n shr 8) and 0xFF}.${n and 0xFF}"
    }
    fun email(prefix: String = "user") = "$prefix.${next()}@teste.petlives.local"

    /** Microchip/SISBOV válido (15 dígitos) e único. */
    fun microchip(): String = (900_000_000_000_000L + next()).toString()

    // ------------------------------------------------------------ usuários

    fun user(profile: Profile, companies: Collection<UUID> = emptyList(), addresses: Collection<UUID> = emptyList(), tutorId: UUID? = null, status: String = "ACTIVE", email: String = email(profile.name.lowercase())): TestUser {
        val id = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO app_user (id, source_device, email, name, password_hash, profile, status, tutor_id) VALUES (:id, 'SYSTEM', :e, :n, :h, :p, :s, :t)",
        ).param("id", id).param("e", email).param("n", "Usuário ${profile.name} ${next()}").param("h", hash).param("p", profile.name).param("s", status).param("t", tutorId).update()
        companies.forEach { c ->
            jdbc.sql("INSERT INTO user_company_link (id, source_device, user_id, company_id) VALUES (:id, 'SYSTEM', :u, :c)").param("id", Uuid7.generate()).param("u", id).param("c", c).update()
        }
        addresses.forEach { a ->
            jdbc.sql("INSERT INTO user_address_link (id, source_device, user_id, address_id) VALUES (:id, 'SYSTEM', :u, :a)").param("id", Uuid7.generate()).param("u", id).param("a", a).update()
        }
        // O access token carrega `sid` = família de um refresh token ativo (como no login real).
        val sessionId = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO refresh_token (id, user_id, token_hash, family_id, source_device, issued_at, expires_at) " +
                "VALUES (:id, :u, :h, :f, 'SYSTEM', now(), now() + interval '8 days')",
        ).param("id", Uuid7.generate()).param("u", id).param("h", Pseudonymizer.sha256Hex(UUID.randomUUID().toString())).param("f", sessionId).update()
        return TestUser(id, email, password, profile, jwt.issue(id, profile, null, sessionId).token, tutorId, sessionId)
    }

    fun admin() = user(Profile.ADMIN)
    fun vet(companies: Collection<UUID>, addresses: Collection<UUID>) = user(Profile.VET, companies, addresses)
    fun observer(companies: Collection<UUID>, addresses: Collection<UUID>) = user(Profile.OBSERVER, companies, addresses)
    fun tutorUser(tutorId: UUID, companies: Collection<UUID>, addresses: Collection<UUID>) = user(Profile.TUTOR, companies, addresses, tutorId)

    // ------------------------------------------------------------ cadastros

    fun company(name: String = "Empresa ${next()}"): UUID {
        val id = Uuid7.generate()
        jdbc.sql("INSERT INTO company (id, source_device, legal_name, status) VALUES (:id, 'SYSTEM', :n, 'ACTIVE')").param("id", id).param("n", name).update()
        return id
    }

    fun address(companyId: UUID, name: String = "Endereço ${next()}"): UUID {
        val id = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO address (id, source_device, company_id, name, type, city, state, country, status) VALUES (:id, 'SYSTEM', :c, :n, 'FARM', 'Tubarão', 'SC', 'BR', 'ACTIVE')",
        ).param("id", id).param("c", companyId).param("n", name).update()
        return id
    }

    fun tutor(companyId: UUID, name: String = "Tutor ${next()}", phone: String? = "(48) 99999-0000", email: String? = email("tutor")): UUID {
        val id = Uuid7.generate()
        jdbc.sql("INSERT INTO tutor (id, source_device, company_id, name, phone, email) VALUES (:id, 'SYSTEM', :c, :n, :p, :e)")
            .param("id", id).param("c", companyId).param("n", name).param("p", phone).param("e", email).update()
        return id
    }

    fun speciesId(code: String = "DOG"): UUID = jdbc.sql("SELECT id FROM species WHERE code = :c").param("c", code).query(UUID::class.java).single()

    fun breedId(speciesCode: String = "DOG"): UUID =
        jdbc.sql("SELECT b.id FROM breed b JOIN species s ON s.id = b.species_id WHERE s.code = :c AND b.active ORDER BY b.code LIMIT 1").param("c", speciesCode).query(UUID::class.java).single()

    /** A semente não traz cores de pelagem: cria uma nova (código único) para a espécie. */
    fun coatColorId(speciesCode: String = "DOG"): UUID {
        val id = Uuid7.generate()
        jdbc.sql("INSERT INTO coat_color (id, source_device, code, species_id, name) VALUES (:id, 'SYSTEM', :c, :s, 'Cor de teste')")
            .param("id", id).param("c", "TESTE-${next()}").param("s", speciesId(speciesCode)).update()
        return id
    }

    fun animal(addressId: UUID, tutorId: UUID? = null, sex: String = "FEMALE", speciesCode: String = "DOG", name: String = "Animal ${next()}", birthDate: LocalDate? = LocalDate.now().minusYears(3), status: String = "ACTIVE", createdBy: UUID? = null): UUID {
        val id = Uuid7.generate()
        jdbc.sql(
            "INSERT INTO animal (id, source_device, created_by, name, species_id, breed_kind, sex, birth_date, address_id, tutor_id, status) " +
                "VALUES (:id, 'SYSTEM', :cb, :n, :s, 'UNDEFINED', :sex, :b, :a, :t, :st)",
        ).param("id", id).param("cb", createdBy).param("n", name).param("s", speciesId(speciesCode)).param("sex", sex).param("b", birthDate).param("a", addressId).param("t", tutorId).param("st", status).update()
        return id
    }
}
