package de.arbeitszeiterfassung.backend.benutzer.application

import de.arbeitszeiterfassung.backend.benutzer.domain.Benutzer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerkennungBereitsVergeben
import de.arbeitszeiterfassung.backend.benutzer.domain.EmailBereitsVergeben
import de.arbeitszeiterfassung.backend.benutzer.domain.Identitaetskonflikt
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentitaetNichtGefunden
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProviderFehler
import de.arbeitszeiterfassung.backend.benutzer.domain.RollenRepository
import de.arbeitszeiterfassung.backend.audit.domain.AuditAktion
import de.arbeitszeiterfassung.backend.audit.domain.AuditEreignis
import de.arbeitszeiterfassung.backend.audit.domain.AuditSchreibschnittstelle
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

@ConfigurationProperties("benutzer.entwicklung")
data class Entwicklungsmitarbeiter(val mitarbeiterIds: Set<UUID> = emptySet())

class AdminDeaktivierungGesperrt : RuntimeException("Administratorkonten können derzeit nicht deaktiviert werden.")
class StatusAbgleichErforderlich : RuntimeException("Der Kontostatus muss mit Supabase abgeglichen werden.")
class BenutzerNichtGefunden : RuntimeException("Das Anwendungskonto wurde nicht gefunden.")
class EmailAbgleichErforderlich : RuntimeException("Die E-Mail-Adresse muss mit Supabase abgeglichen werden.")

class MitarbeiterUnbekannt : RuntimeException("Der Mitarbeiter ist für die Anlage nicht freigegeben.")
class MitarbeiterBereitsZugeordnet : RuntimeException("Für den Mitarbeiter besteht bereits ein Konto.")
class AnlageAbgleichErforderlich : RuntimeException("Der Zustand der Benutzeranlage muss geprüft werden.")

class SupabaseZuordnungFehlt : RuntimeException("Das Anwendungskonto ist noch keinem Supabase-Benutzer zugeordnet.")

@Service
@EnableConfigurationProperties(Entwicklungsmitarbeiter::class)
class BenutzerService(
    private val benutzerRepository: BenutzerRepository,
    private val rollenRepository: RollenRepository,
    private val identitaeten: IdentityProvider,
    private val audit: AuditSchreibschnittstelle,
    private val handelnderBenutzer: HandelnderBenutzer,
    private val transaktion: TransactionTemplate,
    private val entwicklungsmitarbeiter: Entwicklungsmitarbeiter
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun listeBenutzer(): List<Benutzer> = benutzerRepository.findeAlle()

    fun aendereStatus(id: UUID, aktiv: Boolean) {
        val akteur = handelnderBenutzer.id()
        var aufgerufeneIdentitaet: String? = null
        val deaktivierungsfehler = try {
            transaktion.execute {
                val konto = benutzerRepository.findeNachIdGesperrt(id) ?: throw BenutzerNichtGefunden()
                if (!aktiv && konto.rollen.any { it.bezeichnung == "ADMINISTRATION" }) {
                    throw AdminDeaktivierungGesperrt()
                }

                val identitaetsId = konto.supabaseUserId?.toString() ?: throw SupabaseZuordnungFehlt()
                check(benutzerRepository.aktualisiereStatus(id, aktiv))
                aufgerufeneIdentitaet = identitaetsId
                val fehler = try {
                    if (aktiv) identitaeten.aktiviereIdentitaet(identitaetsId)
                    else identitaeten.deaktiviereIdentitaet(identitaetsId)
                    null
                } catch (fehler: IdentityProviderFehler) {
                    log.warn("Kontostatus nicht bestätigt: benutzerId={}, supabaseUserId={}, aktiv={}", id, identitaetsId, aktiv)
                    if (aktiv) throw fehler
                    // Bei Deaktivierung zuerst die lokale Sperre committen, dann den Fehler melden.
                    fehler
                }
                val aktion = when {
                    fehler != null -> AuditAktion.IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN
                    aktiv -> AuditAktion.BENUTZER_AKTIVIERT
                    else -> AuditAktion.BENUTZER_DEAKTIVIERT
                }
                val neuwerte = if (fehler == null) mapOf("aktiv" to aktiv.toString())
                    else mapOf("aktiv" to "false", "gewünschterStatus" to "false")
                audit.protokolliere(AuditEreignis(akteur, aktion, "BENUTZER", id.toString(),
                    mapOf("aktiv" to konto.aktiv.toString()), neuwerte))
                fehler
            }
        } catch (fehler: RuntimeException) {
            if (aufgerufeneIdentitaet == null || fehler is IdentityProviderFehler) throw fehler
            log.error("Kontostatus nach Transaktionsfehler abgleichen: benutzerId={}, supabaseUserId={}", id, aufgerufeneIdentitaet)
            throw StatusAbgleichErforderlich()
        }
        if (deaktivierungsfehler != null) throw deaktivierungsfehler
    }

    fun aendereEmail(id: UUID, email: String) {
        val akteur = handelnderBenutzer.id()
        var bestaetigteIdentitaet: String? = null
        try {
            transaktion.executeWithoutResult {
                val konto = benutzerRepository.findeNachIdGesperrt(id) ?: throw BenutzerNichtGefunden()
                val identitaetsId = konto.supabaseUserId?.toString() ?: throw SupabaseZuordnungFehlt()
                check(benutzerRepository.aktualisiereEmail(id, email))
                try {
                    identitaeten.aendereEmail(identitaetsId, email)
                } catch (fehler: IdentityProviderFehler) {
                    // Auch nach einem Timeout kann Supabase die Änderung bereits übernommen haben.
                    if (fehler !is EmailBereitsVergeben && fehler !is Identitaetskonflikt) {
                        log.warn("E-Mail-Änderung nicht bestätigt: benutzerId={}, supabaseUserId={}", id, identitaetsId)
                    }
                    throw fehler
                }
                bestaetigteIdentitaet = identitaetsId
                audit.protokolliere(AuditEreignis(akteur, AuditAktion.BENUTZER_EMAIL_GEAENDERT,
                    "BENUTZER", id.toString(), mapOf("email" to konto.email), mapOf("email" to email)))
            }
        } catch (fehler: RuntimeException) {
            if (bestaetigteIdentitaet == null) throw fehler
            log.error("E-Mail nach fehlgeschlagenem Commit abgleichen: benutzerId={}, supabaseUserId={}", id, bestaetigteIdentitaet)
            throw EmailAbgleichErforderlich()
        }
    }

    fun legeAn(kennung: String, email: String, mitarbeiterId: UUID): UUID {
        val akteur = handelnderBenutzer.id()
        pruefeZuordnung(kennung, mitarbeiterId)
        if (mitarbeiterId !in entwicklungsmitarbeiter.mitarbeiterIds) throw MitarbeiterUnbekannt()

        val rolle = rollenRepository.findeAlle().single { it.bezeichnung == "MITARBEITER" }
        val id = UUID.randomUUID()
        val identitaetsId = identitaeten.legeIdentitaetAn(kennung, email)
        val supabaseUserId = try {
            UUID.fromString(identitaetsId)
        } catch (_: IllegalArgumentException) {
            throw IdentityProviderFehler("Supabase hat eine ungültige Benutzer-ID zurückgegeben.")
        }

        val konto = Benutzer(
            id = id,
            kennung = kennung,
            email = email,
            aktiv = true,
            keycloakId = null,
            mitarbeiterId = mitarbeiterId,
            rollen = setOf(rolle),
            supabaseUserId = supabaseUserId
        )

        try {
            transaktion.executeWithoutResult {
                benutzerRepository.speichere(konto)
                audit.protokolliere(AuditEreignis(akteur, AuditAktion.BENUTZER_ANGELEGT,
                    "BENUTZER", id.toString(), neuwerte = mapOf(
                        "kennung" to kennung, "email" to email, "aktiv" to "true",
                        "mitarbeiterId" to mitarbeiterId.toString(), "rollen" to "MITARBEITER")))
            }
        } catch (fehler: DataIntegrityViolationException) {
            try {
                identitaeten.loescheIdentitaet(supabaseUserId.toString())
            } catch (_: IdentitaetNichtGefunden) {
                // Die anzulegende Identität fehlt bereits.
            } catch (_: IdentityProviderFehler) {
                abgleichErforderlich(id, supabaseUserId)
            }
            pruefeZuordnung(kennung, mitarbeiterId)
            throw fehler
        } catch (_: RuntimeException) {
            // Bei unklarem Commit könnte PostgreSQL bereits auf diese Identität verweisen.
            abgleichErforderlich(id, supabaseUserId)
        }
        return id
    }

    private fun pruefeZuordnung(kennung: String, mitarbeiterId: UUID) {
        if (benutzerRepository.existiertKennung(kennung)) throw BenutzerkennungBereitsVergeben()
        if (benutzerRepository.existiertMitarbeiterzuordnung(mitarbeiterId)) throw MitarbeiterBereitsZugeordnet()
    }

    private fun abgleichErforderlich(id: UUID, supabaseUserId: UUID): Nothing {
        log.error("Benutzeranlage abgleichen: benutzerId={}, supabaseUserId={}", id, supabaseUserId)
        throw AnlageAbgleichErforderlich()
    }
}
