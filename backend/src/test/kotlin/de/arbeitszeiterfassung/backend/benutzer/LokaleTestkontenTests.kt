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
import de.arbeitszeiterfassung.backend.benutzer.domain.Identitaetszustand
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@SpringBootTest
@Import(PostgreSqlTestConfiguration::class)
class LokaleTestkontenTests @Autowired constructor(
    private val konten: BenutzerRepository,
    private val rollen: RollenRepository,
    private val transaktion: TransactionTemplate
) {
    @Test
    fun `Lokale Initialisierung verknuepft Supabase und erhaelt Rollen und Status`() {
        val adminSubject = UUID.randomUUID()
        val mitarbeiterSubject = UUID.randomUUID()
        val env = MockEnvironment()
            .withProperty("LOKALER_ADMIN_SUPABASE_ID", adminSubject.toString())
            .withProperty("LOKALER_MITARBEITER_SUPABASE_ID", mitarbeiterSubject.toString())
        val identitaeten = mock(IdentityProvider::class.java)

        `when`(identitaeten.leseIdentitaetszustand(adminSubject.toString()))
            .thenReturn(Identitaetszustand(adminSubject.toString(), "admin@example.test", true))
        `when`(identitaeten.leseIdentitaetszustand(mitarbeiterSubject.toString()))
            .thenReturn(Identitaetszustand(mitarbeiterSubject.toString(), "mitarbeiter@example.test", true))

        val initialisierung = LokaleTestkonten(konten, rollen, env, identitaeten)
        fun starten() = transaktion.executeWithoutResult { initialisierung.run(DefaultApplicationArguments()) }

        starten()

        val admin = assertNotNull(konten.findeNachSupabaseUserId(adminSubject))
        val mitarbeiter = assertNotNull(konten.findeNachSupabaseUserId(mitarbeiterSubject))
        assertEquals(setOf("ADMINISTRATION"), admin.rollen.map { it.bezeichnung }.toSet())
        assertEquals(setOf("MITARBEITER"), mitarbeiter.rollen.map { it.bezeichnung }.toSet())
        assertEquals("admin@example.test", admin.email)
        assertNull(admin.keycloakId)

        val geaendert = admin.copy(aktiv = false, rollen = emptySet())
        konten.speichere(geaendert)
        starten()
        assertEquals(geaendert, konten.findeNachId(admin.id))

        env.withProperty("LOKALER_ADMIN_SUPABASE_ID", UUID.randomUUID().toString())
        assertFailsWith<IllegalStateException> { starten() }
        assertEquals(geaendert, konten.findeNachId(admin.id))
    }
}
