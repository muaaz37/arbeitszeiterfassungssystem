package de.arbeitszeiterfassung.backend.benutzer

import de.arbeitszeiterfassung.backend.PostgreSqlTestConfiguration
import de.arbeitszeiterfassung.backend.benutzer.domain.Benutzer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import java.util.UUID
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgreSqlTestConfiguration::class)
class BenutzerstatusTests @Autowired constructor(
    private val mvc: MockMvc,
    private val konten: BenutzerRepository,
    private val rollen: RollenRepository,
    private val sql: JdbcTemplate
) {
    @MockitoBean
    lateinit var identitaeten: IdentityProvider

    private fun konto(vararg namen: String): Benutzer {
        val rollenNachName = rollen.findeAlle().associateBy { it.bezeichnung }
        return konten.speichere(konten.speichereAktivesTestkonto().copy(rollen = namen.map { rollenNachName.getValue(it) }.toSet()))
    }

    private fun patch(id: UUID, body: String, aufrufer: Benutzer?) = mvc.patch("/api/v1/benutzer/{id}/status", id) {
        if (aufrufer != null) with(jwt().jwt { it.subject(aufrufer.supabaseSubject) })
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private val sperren = """{"aktiv":false}"""
    private val freigeben = """{"aktiv":true}"""

    @Test
    fun `Statuswechsel erhaelt die Kontodaten und wirkt beim naechsten Zugriff`() {
        val admin = konto("ADMINISTRATION")
        val ziel = konto("MITARBEITER")
        val token = jwt().jwt { it.subject(ziel.supabaseSubject) }

        patch(ziel.id, sperren, admin).andExpect { status { isNoContent() }; content { string("") } }
        assertEquals(ziel.copy(aktiv = false), konten.findeNachId(ziel.id))
        verify(identitaeten).deaktiviereIdentitaet(ziel.supabaseSubject)
        mvc.get("/api/v1/me/permissions") { with(token) }.andExpect { status { isForbidden() } }

        patch(ziel.id, freigeben, admin).andExpect { status { isNoContent() } }
        assertEquals(ziel, konten.findeNachId(ziel.id))
        verify(identitaeten).aktiviereIdentitaet(ziel.supabaseSubject)
        mvc.get("/api/v1/me/permissions") { with(token) }.andExpect { status { isOk() } }
    }

    @Test
    fun `Administratoren sind auch mit mehreren Rollen gegen Deaktivierung geschuetzt`() {
        val ziel = konto("MITARBEITER", "ADMINISTRATION")
        patch(ziel.id, sperren, konto("ADMINISTRATION")).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("ADMIN_DEAKTIVIERUNG_GESPERRT") }
        }
        assertEquals(ziel, konten.findeNachId(ziel.id))
        verifyNoInteractions(identitaeten)
    }

    @Test
    fun `Ein Supabase-Fehler bei Sperre oder Freigabe laesst das Konto gesperrt`() {
        val admin = konto("ADMINISTRATION")
        val ziel = konto("MITARBEITER")
        doThrow(IdentitaetsanbieterNichtErreichbar()).`when`(identitaeten).deaktiviereIdentitaet(ziel.supabaseSubject)
        doThrow(IdentitaetsanbieterNichtErreichbar()).`when`(identitaeten).aktiviereIdentitaet(ziel.supabaseSubject)
        for (body in listOf(sperren, freigeben)) {
            patch(ziel.id, body, admin).andExpect { status { isBadGateway() } }
            assertEquals(ziel.copy(aktiv = false), konten.findeNachId(ziel.id))
            mvc.get("/api/v1/me/permissions") { with(jwt().jwt { it.subject(ziel.supabaseSubject) }) }
                .andExpect { status { isForbidden() } }
        }
        assertEquals(listOf("IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN"),
            sql.queryForList("select aktion from protokolleintrag where objekt_id=?", String::class.java, ziel.id.toString()))
    }

    @Test
    fun `Ungueltige Statuswerte fehlende Konten und unberechtigte Zugriffe werden abgewiesen`() {
        val admin = konto("ADMINISTRATION")
        val ziel = konto("MITARBEITER")
        for (body in listOf("{}", """{"aktiv":null}""", """{"aktiv":"false"}""", """{"aktiv":0}""")) {
            patch(ziel.id, body, admin).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("EINGABE_UNGUELTIG") }
            }
        }
        patch(UUID.randomUUID(), sperren, admin).andExpect { status { isNotFound() } }
        patch(ziel.id, sperren, null).andExpect { status { isUnauthorized() } }
        patch(ziel.id, sperren, ziel).andExpect { status { isForbidden() } }
        assertEquals(ziel, konten.findeNachId(ziel.id))
        verifyNoInteractions(identitaeten)
    }
}
