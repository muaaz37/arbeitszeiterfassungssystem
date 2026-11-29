package de.arbeitszeiterfassung.backend.benutzer

import de.arbeitszeiterfassung.backend.PostgreSqlTestConfiguration
import de.arbeitszeiterfassung.backend.benutzer.application.LokaleTestkonten
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import de.arbeitszeiterfassung.backend.benutzer.domain.RollenRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.mock.env.MockEnvironment
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@SpringBootTest
@Import(PostgreSqlTestConfiguration::class)
class LokaleTestkontenTests @Autowired constructor(
    private val konten: BenutzerRepository,
    private val rollen: RollenRepository,
    private val transaktion: TransactionTemplate
) {
    @Test
    fun `Lokale Initialisierung erhaelt Rollen und Status und gleicht neu importierte Identitaeten ab`() {
        val adminSubject = UUID.randomUUID().toString()
        val mitarbeiterSubject = UUID.randomUUID().toString()
        val env = MockEnvironment()
            .withProperty("LOKALER_ADMIN_KEYCLOAK_ID", adminSubject)
            .withProperty("LOKALER_MITARBEITER_KEYCLOAK_ID", mitarbeiterSubject)
        val initialisierung = LokaleTestkonten(konten, rollen, env)
        fun starten() = transaktion.executeWithoutResult { initialisierung.run(DefaultApplicationArguments()) }
        starten()
        val admin = assertNotNull(konten.findeNachKeycloakId(adminSubject))
        assertEquals(setOf("ADMINISTRATION"), admin.rollen.map { it.bezeichnung }.toSet())
        assertEquals(setOf("MITARBEITER"), assertNotNull(konten.findeNachKeycloakId(mitarbeiterSubject)).rollen.map { it.bezeichnung }.toSet())
        val geaendert = admin.copy(aktiv = false, rollen = emptySet())
        konten.speichere(geaendert)
        starten()
        assertEquals(geaendert, konten.findeNachId(admin.id))
        val neueIdentitaet = UUID.randomUUID().toString()
        env.withProperty("LOKALER_ADMIN_KEYCLOAK_ID", neueIdentitaet)
        starten()
        assertEquals(geaendert.copy(keycloakId = neueIdentitaet), konten.findeNachId(admin.id))
        assertEquals(2, konten.findeAlle().count { it.kennung in setOf("test-app-admin", "test-user") })
    }
}
