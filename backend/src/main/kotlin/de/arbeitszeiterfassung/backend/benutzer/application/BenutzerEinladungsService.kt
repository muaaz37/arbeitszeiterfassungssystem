package de.arbeitszeiterfassung.backend.benutzer.application

import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.EinladungNichtMoeglich
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProviderFehler
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataAccessException
import org.springframework.mail.MailException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Service
import org.springframework.transaction.TransactionException
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.util.UriComponentsBuilder
import java.util.UUID

class EinladungsversandFehlgeschlagen :
    IdentityProviderFehler("Die Einladung konnte nicht versendet werden.")

@Service
class BenutzerEinladungsService(
    private val benutzerRepository: BenutzerRepository,
    private val identitaeten: IdentityProvider,
    private val mailSender: JavaMailSender,
    private val transaktion: TransactionTemplate,
    @Value("\${benutzer.einladung.absender}") private val absender: String,
    @Value("\${benutzer.einladung.frontend-url}") private val frontendUrl: String
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun sendeNachAnlage(id: UUID): Boolean =
        try {
            sende(id)
            true
        } catch (_: IdentityProviderFehler) {
            versandNichtBestaetigt(id)
        } catch (_: DataAccessException) {
            versandNichtBestaetigt(id)
        } catch (_: TransactionException) {
            versandNichtBestaetigt(id)
        }

    fun sende(id: UUID) {
        transaktion.executeWithoutResult {
            val konto = benutzerRepository.findeNachIdGesperrt(id) ?: throw BenutzerNichtGefunden()
            if (!konto.aktiv) {
                throw EinladungNichtMoeglich("Für ein deaktiviertes Konto kann keine Einladung versendet werden.")
            }

            val supabaseId = konto.supabaseUserId ?: throw SupabaseZuordnungFehlt()
            val token = identitaeten.erzeugeEinladungstoken(supabaseId.toString(), konto.email)
            val link = UriComponentsBuilder.fromUriString(frontendUrl.trimEnd('/'))
                .path("/konto/erstes-passwort")
                .fragment("token_hash=$token")
                .build()
                .encode()
                .toUriString()

            val nachricht = SimpleMailMessage().apply {
                setFrom(absender)
                setTo(konto.email)
                setSubject("Dein Zugang zur Arbeitszeiterfassung")
                setText(
                    """
                    Für dich wurde ein Konto in der Arbeitszeiterfassung angelegt.

                    Setze dein erstes Passwort über diesen Link:
                    $link

                    Der Link ist zeitlich begrenzt und nur einmal verwendbar.
                    """.trimIndent()
                )
            }

            try {
                mailSender.send(nachricht)
            } catch (_: MailException) {
                throw EinladungsversandFehlgeschlagen()
            }
        }
    }

    private fun versandNichtBestaetigt(id: UUID): Boolean {
        log.warn("Einladungsversand nach Benutzeranlage nicht bestätigt: benutzerId={}", id)
        return false
    }
}
