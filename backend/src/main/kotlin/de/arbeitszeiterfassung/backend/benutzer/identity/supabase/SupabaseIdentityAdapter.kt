package de.arbeitszeiterfassung.backend.benutzer.identity.supabase

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import de.arbeitszeiterfassung.backend.benutzer.domain.EmailBereitsVergeben
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentitaetNichtGefunden
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentitaetsanbieterNichtErreichbar
import de.arbeitszeiterfassung.backend.benutzer.domain.Identitaetskonflikt
import de.arbeitszeiterfassung.backend.benutzer.domain.Identitaetszustand
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProviderFehler
import de.arbeitszeiterfassung.backend.benutzer.domain.TechnischerZugriffAbgelehnt
import de.arbeitszeiterfassung.backend.benutzer.domain.EinladungNichtMoeglich
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.net.http.HttpClient
import java.time.Duration
import java.time.Instant
import java.util.UUID

class SupabaseIdentityAdapter(
    basisUrl: String,
    private val adminApiSchluessel: String,
    builder: RestClient.Builder = RestClient.builder().requestFactory(
        JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build()
        ).apply {
            setReadTimeout(Duration.ofSeconds(5))
        }
    )
) : IdentityProvider {

    private val restClient = builder
        .baseUrl(basisUrl.trimEnd('/'))
        .defaultHeader("apikey", adminApiSchluessel)
        .build()

    override fun legeIdentitaetAn(kennung: String, email: String): String =
        supabaseAufruf {
            val benutzer = restClient.post()
                .uri("/auth/v1/admin/users")
                .contentType(MediaType.APPLICATION_JSON)
                .body(mapOf(
                    "email" to email,
                    "email_confirm" to false,
                    "app_metadata" to mapOf("kennung" to kennung)
                ))
                .retrieve()
                .body(SupabaseBenutzer::class.java)
                ?: throw IdentityProviderFehler("Supabase hat keine Benutzer-ID zurückgegeben.")

            benutzer.id.toString()
        }

    override fun aendereEmail(identitaetsId: String, email: String) {
        aktualisiereIdentitaet(alsUuid(identitaetsId), mapOf("email" to email))
    }

    override fun aktiviereIdentitaet(identitaetsId: String) {
        aktualisiereIdentitaet(alsUuid(identitaetsId), mapOf("ban_duration" to "none"))
    }

    override fun deaktiviereIdentitaet(identitaetsId: String) {
        aktualisiereIdentitaet(alsUuid(identitaetsId), mapOf("ban_duration" to "876000h"))
    }

    override fun leseIdentitaetszustand(identitaetsId: String): Identitaetszustand {
        val id = alsUuid(identitaetsId)
        val benutzer = supabaseAufruf {
            restClient.get()
                .uri("/auth/v1/admin/users/{id}", id)
                .retrieve()
                .body(SupabaseBenutzer::class.java)
                .bestaetigeIdentitaet(id)
        }

        return Identitaetszustand(
            benutzer.id.toString(),
            benutzer.email,
            benutzer.gesperrtBis?.isAfter(Instant.now()) != true
        )
    }

    override fun loescheIdentitaet(identitaetsId: String) {
        val id = alsUuid(identitaetsId)
        supabaseAufruf {
            restClient.delete()
                .uri("/auth/v1/admin/users/{id}", id)
                .retrieve()
                .toBodilessEntity()
        }
    }

    override fun erzeugeEinladungstoken(identitaetsId: String, email: String): String {
        val id = alsUuid(identitaetsId)
        val benutzer = supabaseAufruf {
            restClient.get()
                .uri("/auth/v1/admin/users/{id}", id)
                .retrieve()
                .body(SupabaseBenutzer::class.java)
                .bestaetigeIdentitaet(id)
        }

        val jetzt = Instant.now()

        if (!email.equals(benutzer.email, ignoreCase = true)) {
            throw EinladungNichtMoeglich("Die E-Mail-Adresse muss zuerst mit Supabase abgeglichen werden.")
        }
        if (benutzer.gesperrtBis?.isAfter(jetzt) == true) {
            throw EinladungNichtMoeglich("Für ein gesperrtes Konto kann keine Einladung versendet werden.")
        }
        if (benutzer.emailBestaetigtAm != null) {
            throw EinladungNichtMoeglich(
                "Die E-Mail-Adresse wurde bereits bestätigt. Der Mitarbeiter kann die Passwortwiederherstellung nutzen."
            )
        }
        if (benutzer.recoveryGesendetAm?.isAfter(jetzt.minusSeconds(60)) == true) {
            throw EinladungNichtMoeglich("Bitte warte eine Minute, bevor du erneut eine Einladung versendest.")
        }

        return supabaseAufruf {
            val link = restClient.post()
                .uri("/auth/v1/admin/generate_link")
                .contentType(MediaType.APPLICATION_JSON)
                .body(mapOf("type" to "recovery", "email" to email))
                .retrieve()
                .body(SupabaseEinladungslink::class.java)

            if (link == null || link.id != id || link.tokenHash.isNullOrBlank()) {
                throw IdentityProviderFehler("Supabase hat keinen gültigen Einladungslink zurückgegeben.")
            }

            link.tokenHash
        }
    }

    private fun aktualisiereIdentitaet(id: UUID, aenderungen: Map<String, String>) {
        supabaseAufruf {
            restClient.put()
                .uri("/auth/v1/admin/users/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(aenderungen)
                .retrieve()
                .body(SupabaseBenutzer::class.java)
                .bestaetigeIdentitaet(id)
        }
    }

    private fun alsUuid(id: String): UUID =
        try {
            UUID.fromString(id)
        } catch (_: IllegalArgumentException) {
            throw IdentitaetNichtGefunden()
        }

    private fun SupabaseBenutzer?.bestaetigeIdentitaet(id: UUID): SupabaseBenutzer {
        if (this == null || this.id != id) {
            throw IdentityProviderFehler("Supabase hat die erwartete Identität nicht bestätigt.")
        }
        return this
    }

    private fun <T> supabaseAufruf(aufruf: () -> T): T =
        try {
            if (adminApiSchluessel.isBlank()) throw TechnischerZugriffAbgelehnt()
            aufruf()
        } catch (fehler: RestClientResponseException) {
            val status = fehler.statusCode.value()
            val fehlercode = runCatching {
                fehler.getResponseBodyAs(SupabaseFehler::class.java)?.code
            }.getOrNull()

            throw when {
                status == 401 || status == 403 -> TechnischerZugriffAbgelehnt()
                status == 404 || fehlercode == "user_not_found" -> IdentitaetNichtGefunden()
                fehlercode in setOf("email_exists", "user_already_exists") -> EmailBereitsVergeben()
                status == 409 -> Identitaetskonflikt()
                status == 429 || status >= 500 -> IdentitaetsanbieterNichtErreichbar()
                else -> IdentityProviderFehler("Supabase hat den Vorgang nicht bestätigt.")
            }
        } catch (_: ResourceAccessException) {
            throw IdentitaetsanbieterNichtErreichbar()
        } catch (_: RestClientException) {
            throw IdentityProviderFehler("Die Antwort von Supabase konnte nicht verarbeitet werden.")
        }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SupabaseBenutzer(
        val id: UUID,
        val email: String? = null,
        @param:JsonProperty("banned_until") val gesperrtBis: Instant? = null,
        @param:JsonProperty("email_confirmed_at") val emailBestaetigtAm: Instant? = null,
        @param:JsonProperty("recovery_sent_at") val recoveryGesendetAm: Instant? = null
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SupabaseFehler(
        @param:JsonProperty("error_code") val code: String? = null
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class SupabaseEinladungslink(
        val id: UUID,
        @param:JsonProperty("hashed_token") val tokenHash: String? = null
    )
}
