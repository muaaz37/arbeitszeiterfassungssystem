package de.arbeitszeiterfassung.backend.benutzer.application

import de.arbeitszeiterfassung.backend.benutzer.domain.Benutzer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import de.arbeitszeiterfassung.backend.benutzer.domain.RollenRepository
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
    private val environment: Environment,
    private val identitaeten: IdentityProvider
) : ApplicationRunner {
    @Transactional
    override fun run(args: ApplicationArguments) {
        val rollenNachName = rollen.findeAlle().associateBy { it.bezeichnung }

        fun initialisiere(
            id: String,
            mitarbeiterId: String,
            kennung: String,
            subjectVariable: String,
            rolle: String
        ) {
            val subject = environment.getProperty(subjectVariable)?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return
            val supabaseId = try {
                UUID.fromString(subject).also {
                    require(it.toString().equals(subject, ignoreCase = true))
                }
            } catch (_: IllegalArgumentException) {
                error("$subjectVariable muss eine gültige Supabase-UUID enthalten.")
            }

            val benutzerId = UUID.fromString(id)
            val vorhanden = konten.findeNachId(benutzerId)
            val zugeordnet = konten.findeNachSupabaseUserId(supabaseId)

            check(vorhanden?.supabaseUserId == null || vorhanden.supabaseUserId == supabaseId) {
                "Das lokale Konto $kennung hat bereits eine andere Supabase-Zuordnung."
            }
            check(zugeordnet == null || zugeordnet.id == benutzerId) {
                "Die Supabase-Identität für $kennung gehört bereits einem anderen Anwendungskonto."
            }

            if (vorhanden?.supabaseUserId == supabaseId) return

            val identitaet = identitaeten.leseIdentitaetszustand(supabaseId.toString())
            check(identitaet.aktiv) { "Die Supabase-Identität für $kennung ist gesperrt." }
            val email = checkNotNull(identitaet.email?.trim()?.takeIf { it.isNotEmpty() }) {
                "Die Supabase-Identität für $kennung hat keine E-Mail-Adresse."
            }

            val konto = if (vorhanden == null) {
                Benutzer(
                    id = benutzerId,
                    kennung = kennung,
                    email = email,
                    aktiv = true,
                    keycloakId = null,
                    mitarbeiterId = UUID.fromString(mitarbeiterId),
                    rollen = setOf(rollenNachName.getValue(rolle)),
                    supabaseUserId = supabaseId
                )
            } else {
                vorhanden.copy(supabaseUserId = supabaseId)
            }

            konten.speichere(konto)
        }

        initialisiere(
            "cbf19448-7194-4cbe-a06d-b2ec8bad4e21",
            "5345a8f8-44d8-409b-8caa-ba7ae2d8bf16",
            "test-app-admin", "LOKALER_ADMIN_SUPABASE_ID", "ADMINISTRATION"
        )
        initialisiere(
            "a4721b29-5db8-462f-b361-100bb404ca18",
            "32aacc3c-2831-4d52-840e-b9eb7192598e",
            "test-user", "LOKALER_MITARBEITER_SUPABASE_ID", "MITARBEITER"
        )
    }
}
