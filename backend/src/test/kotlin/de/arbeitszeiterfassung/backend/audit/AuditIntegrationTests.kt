package de.arbeitszeiterfassung.backend.audit

import de.arbeitszeiterfassung.backend.PostgreSqlTestConfiguration
import de.arbeitszeiterfassung.backend.audit.domain.AuditAktion
import de.arbeitszeiterfassung.backend.audit.domain.AuditEreignis
import de.arbeitszeiterfassung.backend.audit.domain.AuditSchreibschnittstelle
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.speichereAktivesTestkonto
import de.arbeitszeiterfassung.backend.zeit.domain.Zeitquelle
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import kotlin.test.*

@SpringBootTest
@Import(PostgreSqlTestConfiguration::class)
class AuditIntegrationTests @Autowired constructor(
    private val audit: AuditSchreibschnittstelle,
    private val konten: BenutzerRepository,
    private val sql: JdbcTemplate,
    private val transaktion: TransactionTemplate
) {
    @MockitoBean
    lateinit var zeit: Zeitquelle

    @Test
    fun `Vollstaendiger Eintrag verwendet Serverzeit und bleibt unveraenderlich`() {
        val konto = konten.speichereAktivesTestkonto()
        val jetzt = Instant.parse("2026-11-29T12:34:56Z")
        `when`(zeit.jetzt()).thenReturn(jetzt)
        val ereignis = AuditEreignis(konto.id, AuditAktion.BENUTZER_EMAIL_GEAENDERT,
            "BENUTZER", konto.id.toString(), mapOf("email" to "alt@example.test"), mapOf("email" to "neu@example.test"))
        transaktion.executeWithoutResult { audit.protokolliere(ereignis) }
        val row = sql.queryForMap("select * from protokolleintrag where objekt_id = ?", konto.id.toString())
        assertNotNull(row["protokolleintrag_id"])
        assertEquals(konto.id, row["benutzer_id"])
        assertEquals(jetzt, (row["zeitpunkt"] as java.sql.Timestamp).toInstant())
        assertEquals("BENUTZER_EMAIL_GEAENDERT", row["aktion"])
        assertEquals("BENUTZER", row["objekttyp"])
        assertEquals("alt@example.test", sql.queryForObject("select altwerte->>'email' from protokolleintrag where objekt_id = ?", String::class.java, konto.id.toString()))
        assertEquals("neu@example.test", sql.queryForObject("select neuwerte->>'email' from protokolleintrag where objekt_id = ?", String::class.java, konto.id.toString()))
        assertFails { sql.update("update protokolleintrag set aktion='MANIPULIERT' where objekt_id = ?", konto.id.toString()) }
        assertFails { sql.update("delete from protokolleintrag where objekt_id = ?", konto.id.toString()) }
    }

    @Test
    fun `Fachliche Aenderung und Audit werden gemeinsam committet oder zurueckgerollt`() {
        val konto = konten.speichereAktivesTestkonto()
        `when`(zeit.jetzt()).thenReturn(Instant.parse("2026-11-29T12:00:00Z"))
        val event = AuditEreignis(konto.id, AuditAktion.BENUTZER_DEAKTIVIERT, "BENUTZER", konto.id.toString(),
            mapOf("aktiv" to "true"), mapOf("aktiv" to "false"))
        assertFailsWith<IllegalStateException> {
            transaktion.executeWithoutResult {
                konten.aktualisiereStatus(konto.id, false)
                audit.protokolliere(event)
                error("Fehler nach beiden Schreiboperationen")
            }
        }
        assertTrue(konten.findeNachId(konto.id)!!.aktiv)
        assertEquals(0L, sql.queryForObject("select count(*) from protokolleintrag where objekt_id=?", Long::class.java, konto.id.toString()))
        transaktion.executeWithoutResult {
            konten.aktualisiereStatus(konto.id, false)
            audit.protokolliere(event)
        }
        assertFalse(konten.findeNachId(konto.id)!!.aktiv)
        assertEquals(1L, sql.queryForObject("select count(*) from protokolleintrag where objekt_id=?", Long::class.java, konto.id.toString()))
        assertFailsWith<IllegalTransactionStateException> { audit.protokolliere(event) }
    }

    @Test
    fun `Auditfehler rollt die vorherige fachliche Aenderung zurueck`() {
        val konto = konten.speichereAktivesTestkonto()
        `when`(zeit.jetzt()).thenReturn(Instant.parse("2026-11-29T12:00:00Z"))
        assertFails {
            transaktion.executeWithoutResult {
                konten.aktualisiereEmail(konto.id, "neu@example.test")
                audit.protokolliere(AuditEreignis(java.util.UUID.randomUUID(), AuditAktion.BENUTZER_EMAIL_GEAENDERT,
                    "BENUTZER", konto.id.toString(), mapOf("email" to konto.email), mapOf("email" to "neu@example.test")))
            }
        }
        assertEquals(konto, konten.findeNachId(konto.id))
    }

    @Test
    fun `Zugangsdatenfelder werden an der Auditschnittstelle abgewiesen`() {
        val id = java.util.UUID.randomUUID()
        for (feld in listOf("password", "clientSecret", "access_token", "refresh_token")) {
            assertFailsWith<IllegalArgumentException> {
                AuditEreignis(id, AuditAktion.BENUTZER_ANGELEGT, "BENUTZER", id.toString(), neuwerte = mapOf(feld to "vertraulich"))
            }
        }
    }
}
