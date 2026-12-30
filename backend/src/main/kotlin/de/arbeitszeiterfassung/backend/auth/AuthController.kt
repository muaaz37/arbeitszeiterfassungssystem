package de.arbeitszeiterfassung.backend.auth

import de.arbeitszeiterfassung.backend.benutzer.application.BenutzerBerechtigungsService
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

data class AuthMeResponse(
    val subject: String,
    val username: String
)

@RestController
class AuthController(
    private val berechtigungsService: BenutzerBerechtigungsService
) {
    @GetMapping("/api/v1/auth/me")
    fun me(@AuthenticationPrincipal jwt: Jwt): AuthMeResponse {
        val subject = jwt.subject
            ?: throw InvalidBearerTokenException("Subject fehlt")

        val benutzer = berechtigungsService
            .findeAktivenBenutzerFuerSubject(subject)
            ?: throw AccessDeniedException("Kein aktives Anwendungskonto")

        return AuthMeResponse(
            subject = subject,
            username = benutzer.kennung
        )
    }
}
