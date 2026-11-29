package de.arbeitszeiterfassung.backend.benutzer.application

import de.arbeitszeiterfassung.backend.benutzer.domain.Benutzer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.RollenRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Profile
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Component
@Profile("lokal")
@ConditionalOnProperty(name = ["lokale.testkonten.enabled"], havingValue = "true")
class LokaleTestkonten(
    private val konten: BenutzerRepository,
    private val rollen: RollenRepository,
    private val environment: Environment
) : ApplicationRunner {
    @Transactional
    override fun run(args: ApplicationArguments) {
        val rollenNachName = rollen.findeAlle().associateBy { it.bezeichnung }
        fun initialisiere(id: String, mitarbeiterId: String, kennung: String, subjectVariable: String, rolle: String) {
            val subject = environment.getRequiredProperty(subjectVariable)
            val benutzerId = UUID.fromString(id)
            val vorhanden = konten.findeNachKeycloakId(subject) ?: konten.findeNachId(benutzerId)
            if (vorhanden == null) {
                konten.speichere(Benutzer(benutzerId, kennung, "$kennung@example.test", true, subject,
                    UUID.fromString(mitarbeiterId), setOf(rollenNachName.getValue(rolle))))
            } else if (vorhanden.keycloakId != subject) {
                konten.speichere(vorhanden.copy(keycloakId = subject))
            }
        }
        initialisiere("cbf19448-7194-4cbe-a06d-b2ec8bad4e21", "5345a8f8-44d8-409b-8caa-ba7ae2d8bf16",
            "test-app-admin", "LOKALER_ADMIN_KEYCLOAK_ID", "ADMINISTRATION")
        initialisiere("a4721b29-5db8-462f-b361-100bb404ca18", "32aacc3c-2831-4d52-840e-b9eb7192598e",
            "test-user", "LOKALER_MITARBEITER_KEYCLOAK_ID", "MITARBEITER")
        LoggerFactory.getLogger(javaClass).info("Lokale Testkonten sind bereit. Frontend unter http://localhost:4200 öffnen.")
    }
}
