package de.arbeitszeiterfassung.backend.benutzer.application

import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class HandelnderBenutzer(
    private val berechtigungsService: BenutzerBerechtigungsService
) {
    fun id(): UUID {
        val token = SecurityContextHolder.getContext().authentication as? JwtAuthenticationToken
            ?: throw AccessDeniedException("Anmeldung erforderlich")

        val konto = token.token.subject
            ?.let(berechtigungsService::findeAktivenBenutzerFuerSubject)
            ?: throw AccessDeniedException("Kein aktives Anwendungskonto")

        return konto.id
    }
}
