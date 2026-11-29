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
class StatusAbgleichErforderlich : RuntimeException("Der Kontostatus muss mit Keycloak abgeglichen werden.")
class BenutzerNichtGefunden : RuntimeException("Das Anwendungskonto wurde nicht gefunden.")
class EmailAbgleichErforderlich : RuntimeException("Die E-Mail-Adresse muss mit Keycloak abgeglichen werden.")

class MitarbeiterUnbekannt : RuntimeException("Der Mitarbeiter ist für die Anlage nicht freigegeben.")
class MitarbeiterBereitsZugeordnet : RuntimeException("Für den Mitarbeiter besteht bereits ein Konto.")
class AnlageAbgleichErforderlich : RuntimeException("Der Zustand der Benutzeranlage muss geprüft werden.")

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

                check(benutzerRepository.aktualisiereStatus(id, aktiv))
                aufgerufeneIdentitaet = konto.keycloakId
                val fehler = try {
                    if (aktiv) identitaeten.aktiviereIdentitaet(konto.keycloakId)
                    else identitaeten.deaktiviereIdentitaet(konto.keycloakId)
                    null
                } catch (fehler: IdentityProviderFehler) {
                    log.warn("Kontostatus nicht bestätigt: benutzerId={}, keycloakId={}, aktiv={}", id, konto.keycloakId, aktiv)
                    if (aktiv) throw fehler
                    // Bei Deaktivierung zuerst die lokale Sperre committen, dann den Fehler melden.
                    fehler
                }
                val aktion = when {
                    fehler != null -> AuditAktion.KEYCLOAK_STATUS_ABGLEICH_FEHLGESCHLAGEN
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
            log.error("Kontostatus nach Transaktionsfehler abgleichen: benutzerId={}, keycloakId={}", id, aufgerufeneIdentitaet)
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
                check(benutzerRepository.aktualisiereEmail(id, email))
                try {
                    identitaeten.aendereEmail(konto.keycloakId, email)
                } catch (fehler: IdentityProviderFehler) {
                    // Auch nach einem Timeout kann Keycloak die Änderung bereits übernommen haben.
                    if (fehler !is EmailBereitsVergeben && fehler !is Identitaetskonflikt) {
                        log.warn("E-Mail-Änderung nicht bestätigt: benutzerId={}, keycloakId={}", id, konto.keycloakId)
                    }
                    throw fehler
                }
                bestaetigteIdentitaet = konto.keycloakId
                audit.protokolliere(AuditEreignis(akteur, AuditAktion.BENUTZER_EMAIL_GEAENDERT,
                    "BENUTZER", id.toString(), mapOf("email" to konto.email), mapOf("email" to email)))
            }
        } catch (fehler: RuntimeException) {
            if (bestaetigteIdentitaet == null) throw fehler
            log.error("E-Mail nach fehlgeschlagenem Commit abgleichen: benutzerId={}, keycloakId={}", id, bestaetigteIdentitaet)
            throw EmailAbgleichErforderlich()
        }
    }

    fun legeAn(kennung: String, email: String, mitarbeiterId: UUID): UUID {
        val akteur = handelnderBenutzer.id()
        pruefeZuordnung(kennung, mitarbeiterId)
        if (mitarbeiterId !in entwicklungsmitarbeiter.mitarbeiterIds) throw MitarbeiterUnbekannt()

        val rolle = rollenRepository.findeAlle().single { it.bezeichnung == "MITARBEITER" }
        val id = UUID.randomUUID()
        val keycloakId = identitaeten.legeIdentitaetAn(kennung, email)
        val konto = Benutzer(id, kennung, email, aktiv = true, keycloakId, mitarbeiterId, setOf(rolle))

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
                identitaeten.loescheIdentitaet(keycloakId)
            } catch (_: IdentitaetNichtGefunden) {
                // Die anzulegende Identität fehlt bereits.
            } catch (_: IdentityProviderFehler) {
                abgleichErforderlich(id, keycloakId)
            }
            pruefeZuordnung(kennung, mitarbeiterId)
            throw fehler
        } catch (_: RuntimeException) {
            // Bei unklarem Commit könnte PostgreSQL bereits auf diese Identität verweisen.
            abgleichErforderlich(id, keycloakId)
        }
        return id
    }

    private fun pruefeZuordnung(kennung: String, mitarbeiterId: UUID) {
        if (benutzerRepository.existiertKennung(kennung)) throw BenutzerkennungBereitsVergeben()
        if (benutzerRepository.existiertMitarbeiterzuordnung(mitarbeiterId)) throw MitarbeiterBereitsZugeordnet()
    }

    private fun abgleichErforderlich(id: UUID, keycloakId: String): Nothing {
        log.error("Benutzeranlage abgleichen: benutzerId={}, keycloakId={}", id, keycloakId)
        throw AnlageAbgleichErforderlich()
    }
}
