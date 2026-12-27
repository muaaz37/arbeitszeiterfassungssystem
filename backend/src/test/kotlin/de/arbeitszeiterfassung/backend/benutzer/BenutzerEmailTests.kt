package de.arbeitszeiterfassung.backend.benutzer

import de.arbeitszeiterfassung.backend.PostgreSqlTestConfiguration
import de.arbeitszeiterfassung.backend.benutzer.domain.Benutzer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.EmailBereitsVergeben
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentitaetsanbieterNichtErreichbar
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import de.arbeitszeiterfassung.backend.benutzer.domain.RollenRepository
import de.arbeitszeiterfassung.backend.speichereAktivesTestkonto
import de.arbeitszeiterfassung.backend.supabaseSubject
import org.springframework.jdbc.core.JdbcTemplate
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.patch
import java.util.UUID
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgreSqlTestConfiguration::class)
class BenutzerEmailTests @Autowired constructor(
    private val mvc: MockMvc,
    private val konten: BenutzerRepository,
    private val rollen: RollenRepository,
    private val sql: JdbcTemplate
) {
    @MockitoBean
    lateinit var identitaeten: IdentityProvider

    private fun kontoMitRolle(rolle: String, aktiv: Boolean = true): Benutzer {
        val konto = konten.speichereAktivesTestkonto()
        return konten.speichere(konto.copy(aktiv = aktiv, rollen = setOf(rollen.findeAlle().single { it.bezeichnung == rolle })))
    }

    private fun aendern(id: UUID, email: String, aufrufer: Benutzer?) = mvc.patch("/api/v1/benutzer/{id}", id) {
        if (aufrufer != null) with(jwt().jwt { it.subject(aufrufer.supabaseSubject) })
        contentType = MediaType.APPLICATION_JSON
        content = """{"email":"$email"}"""
    }

    @Test
    fun `Admin aendert ausschliesslich die Email im bestehenden Konto`() {
        val ziel = kontoMitRolle("MITARBEITER", aktiv = false)
        val neu = "neu@example.test"
        aendern(ziel.id, neu, kontoMitRolle("ADMINISTRATION")).andExpect {
            status { isNoContent() }
            content { string("") }
        }
        assertEquals(ziel.copy(email = neu), konten.findeNachId(ziel.id))
        assertEquals(ziel.email, sql.queryForObject("select altwerte->>'email' from protokolleintrag where objekt_id=?", String::class.java, ziel.id.toString()))
        assertEquals(neu, sql.queryForObject("select neuwerte->>'email' from protokolleintrag where objekt_id=?", String::class.java, ziel.id.toString()))
        verify(identitaeten).aendereEmail(ziel.supabaseSubject, neu)
    }

    @Test
    fun `Ungueltige Eingabe unbekanntes Konto und unberechtigte Zugriffe aendern keine Identitaet`() {
        val admin = kontoMitRolle("ADMINISTRATION")
        val mitarbeiter = kontoMitRolle("MITARBEITER")
        aendern(mitarbeiter.id, "ungueltig", admin).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("EINGABE_UNGUELTIG") }
        }
        val neu = "neu@example.test"
        aendern(UUID.randomUUID(), neu, admin).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("BENUTZER_NICHT_GEFUNDEN") }
        }
        aendern(mitarbeiter.id, neu, null).andExpect { status { isUnauthorized() } }
        aendern(mitarbeiter.id, neu, mitarbeiter).andExpect { status { isForbidden() } }
        assertEquals(mitarbeiter, konten.findeNachId(mitarbeiter.id))
        verifyNoInteractions(identitaeten)
    }

    @Test
    fun `Supabase-Konflikt und Timeout rollen die Datenbankaenderung zurueck`() {
        val ziel = kontoMitRolle("MITARBEITER")
        val admin = kontoMitRolle("ADMINISTRATION")
        val konflikt = "vergeben@example.test"
        val timeout = "timeout@example.test"
        doThrow(EmailBereitsVergeben()).`when`(identitaeten).aendereEmail(ziel.supabaseSubject, konflikt)
        doThrow(IdentitaetsanbieterNichtErreichbar()).`when`(identitaeten).aendereEmail(ziel.supabaseSubject, timeout)

        aendern(ziel.id, konflikt, admin).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("EMAIL_VERGEBEN") }
        }
        aendern(ziel.id, timeout, admin).andExpect {
            status { isBadGateway() }
            jsonPath("$.code") { value("IDENTITAETSANBIETER_FEHLER") }
        }
        assertEquals(ziel, konten.findeNachId(ziel.id))
        verify(identitaeten).aendereEmail(ziel.supabaseSubject, konflikt)
        verify(identitaeten).aendereEmail(ziel.supabaseSubject, timeout)
        assertEquals(0L, sql.queryForObject("select count(*) from protokolleintrag where objekt_id=?", Long::class.java, ziel.id.toString()))
        verifyNoMoreInteractions(identitaeten)
    }
}
