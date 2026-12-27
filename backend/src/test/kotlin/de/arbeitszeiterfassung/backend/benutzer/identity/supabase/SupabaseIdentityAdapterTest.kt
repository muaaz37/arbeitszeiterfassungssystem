package de.arbeitszeiterfassung.backend.benutzer.identity.supabase

import de.arbeitszeiterfassung.backend.benutzer.domain.EmailBereitsVergeben
import de.arbeitszeiterfassung.backend.benutzer.domain.TechnischerZugriffAbgelehnt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SupabaseIdentityAdapterTest {
    private val basisUrl = "http://localhost"
    private val benutzerId = "24b54441-02b5-485c-a6d1-3a144479247a"
    private val email = "test-user@example.test"
    private val apiSchluessel = "test-api-key"
    private val benutzerUrl = "$basisUrl/auth/v1/admin/users"

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val adapter = SupabaseIdentityAdapter(basisUrl, apiSchluessel, builder)

    @AfterEach
    fun pruefeErwarteteAufrufe() {
        server.verify()
    }

    @Test
    fun `gibt bei erfolgreicher Anlage die Supabase-ID zurueck`() {
        server.expect(requestTo(benutzerUrl))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("apikey", apiSchluessel))
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.email_confirm").value(false))
            .andExpect(jsonPath("$.app_metadata.kennung").value("test-user"))
            .andRespond(withSuccess("""{"id":"$benutzerId"}""", MediaType.APPLICATION_JSON))

        assertEquals(benutzerId, adapter.legeIdentitaetAn("test-user", email))
    }

    @Test
    fun `meldet eine bereits vergebene E-Mail-Adresse`() {
        server.expect(requestTo(benutzerUrl))
            .andExpect(method(HttpMethod.POST))
            .andRespond(
                withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""{"error_code":"email_exists"}""")
            )

        assertFailsWith<EmailBereitsVergeben> {
            adapter.legeIdentitaetAn("test-user", email)
        }
    }

    @Test
    fun `sperrt die angegebene Identitaet`() {
        erwarteAenderungDerSperre("876000h")

        adapter.deaktiviereIdentitaet(benutzerId)
    }

    @Test
    fun `entsperrt die angegebene Identitaet`() {
        erwarteAenderungDerSperre("none")

        adapter.aktiviereIdentitaet(benutzerId)
    }

    @Test
    fun `meldet abgelehnten Zugriff bei einer E-Mail-Aenderung`() {
        server.expect(requestTo("$benutzerUrl/$benutzerId"))
            .andExpect(method(HttpMethod.PUT))
            .andExpect(jsonPath("$.email").value(email))
            .andRespond(withStatus(HttpStatus.FORBIDDEN))

        assertFailsWith<TechnischerZugriffAbgelehnt> {
            adapter.aendereEmail(benutzerId, email)
        }
    }

    private fun erwarteAenderungDerSperre(dauer: String) {
        server.expect(requestTo("$benutzerUrl/$benutzerId"))
            .andExpect(method(HttpMethod.PUT))
            .andExpect(jsonPath("$.ban_duration").value(dauer))
            .andRespond(withSuccess("""{"id":"$benutzerId"}""", MediaType.APPLICATION_JSON))
    }
}
