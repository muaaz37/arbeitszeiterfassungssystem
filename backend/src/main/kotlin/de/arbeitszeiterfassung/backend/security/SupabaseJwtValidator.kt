package de.arbeitszeiterfassung.backend.security

import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component

@Component
class SupabaseJwtValidator : OAuth2TokenValidator<Jwt> {
    private val uuidFormat =
        Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}", RegexOption.IGNORE_CASE)

    override fun validate(token: Jwt): OAuth2TokenValidatorResult {
        val claims = token.claims
        val fehler = when {
            token.expiresAt == null -> "Ablaufzeit fehlt."
            !istUuid(claims["sub"]) -> "Ungültiges Subject."
            !istUuid(claims["session_id"]) -> "Ungültige Sitzungs-ID."
            claims["role"] != "authenticated" -> "Ungültige Sitzungsrolle."
            claims["is_anonymous"] != false -> "Eine nicht anonyme Sitzung ist erforderlich."
            else -> return OAuth2TokenValidatorResult.success()
        }

        return OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", fehler, null))
    }

    private fun istUuid(wert: Any?): Boolean =
        wert is String && uuidFormat.matches(wert)
}
