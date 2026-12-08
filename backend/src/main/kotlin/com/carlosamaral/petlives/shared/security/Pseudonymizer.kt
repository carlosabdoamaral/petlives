package com.carlosamaral.petlives.shared.security

import com.carlosamaral.petlives.shared.config.PetlivesProperties
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.springframework.stereotype.Component

/** HMAC-SHA256 com o salt `petlives.pseudonymization-salt` (hex, 64 caracteres): e-mail e IP de `login_attempt`, exportações. */
@Component
class Pseudonymizer(props: PetlivesProperties) {
    init {
        check(props.pseudonymizationSalt.length >= MIN_SALT_LENGTH) {
            "petlives.pseudonymization-salt (PSEUDONYMIZATION_SALT) deve ter pelo menos $MIN_SALT_LENGTH caracteres (gere com: openssl rand -hex 32)."
        }
    }

    private val key = SecretKeySpec(props.pseudonymizationSalt.toByteArray(Charsets.UTF_8), "HmacSHA256")

    fun hash(value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(value.toByteArray(Charsets.UTF_8)).toHex()
    }

    companion object {
        /** Salt curto e previsível permite reverter o HMAC por dicionário (revisão de segurança, achado 6). */
        const val MIN_SALT_LENGTH = 32

        fun sha256Hex(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).toHex()
        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
