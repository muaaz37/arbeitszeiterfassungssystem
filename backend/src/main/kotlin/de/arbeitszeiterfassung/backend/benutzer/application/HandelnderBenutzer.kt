package de.arbeitszeiterfassung.backend.benutzer.application

import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class HandelnderBenutzer(private val repository: BenutzerRepository) {
    fun id(): UUID {
        val token = SecurityContextHolder.getContext().authentication as? JwtAuthenticationToken
            ?: throw AccessDeniedException("Anmeldung erforderlich")
        val konto = token.token.subject?.let(repository::findeNachKeycloakId)
            ?: throw AccessDeniedException("Anwendungskonto fehlt")
        if (!konto.aktiv) throw AccessDeniedException("Anwendungskonto gesperrt")
        return konto.id
    }
}
