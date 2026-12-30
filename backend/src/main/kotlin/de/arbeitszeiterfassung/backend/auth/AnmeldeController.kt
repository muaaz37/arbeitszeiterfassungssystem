package de.arbeitszeiterfassung.backend.auth

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException
import java.net.http.HttpClient
import java.time.Duration
import java.util.Locale

@RestController
class AnmeldeController(
    private val benutzerRepository: BenutzerRepository,
    private val jwtDecoder: JwtDecoder,
    @Value("\${identity.supabase.basis-url}") basisUrl: String,
    @Value("\${identity.supabase.publishable-key}") private val publishableKey: String
) {
    private val supabase = RestClient.builder()
        .baseUrl(basisUrl.trimEnd('/'))
        .requestFactory(
            JdkClientHttpRequestFactory(
                HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .build()
            ).apply {
                setReadTimeout(Duration.ofSeconds(5))
            }
        )
        .build()

    private val versucheProAdresse = mutableMapOf<String, Int>()
    private val versucheProKennung = mutableMapOf<String, Int>()
    private var fensterBeginn = System.nanoTime()
    private var versucheGesamt = 0

    @PostMapping("/api/v1/auth/login", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun anmelden(
        @Valid @RequestBody anfrage: AnmeldeAnfrage,
        request: HttpServletRequest
    ): ResponseEntity<AnmeldeTokens> {
        val kennung = anfrage.kennung.trim()
        if (!versuchErlaubt(request.remoteAddr, kennung.lowercase(Locale.ROOT))) {
            return ablehnen(HttpStatus.TOO_MANY_REQUESTS)
        }
        if (publishableKey.isBlank()) {
            return ablehnen(HttpStatus.SERVICE_UNAVAILABLE)
        }

        val konto = benutzerRepository.findeNachKennung(kennung)
            ?.takeIf { it.aktiv && it.supabaseUserId != null }

        val sitzung = try {
            supabase.post()
                .uri("/auth/v1/token?grant_type=password")
                .header("apikey", publishableKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    mapOf(
                        "email" to (konto?.email ?: "unbekannt@login.invalid"),
                        "password" to anfrage.passwort
                    )
                )
                .retrieve()
                .body(SupabaseSitzung::class.java)
        } catch (fehler: RestClientResponseException) {
            return when (fehler.statusCode.value()) {
                400, 401, 403, 422 -> ablehnen(HttpStatus.UNAUTHORIZED)
                429 -> ablehnen(HttpStatus.TOO_MANY_REQUESTS)
                else -> ablehnen(HttpStatus.SERVICE_UNAVAILABLE)
            }
        } catch (_: RestClientException) {
            return ablehnen(HttpStatus.SERVICE_UNAVAILABLE)
        }

        val erwartetesSubject = konto?.supabaseUserId?.toString()
            ?: return ablehnen(HttpStatus.UNAUTHORIZED)
        if (sitzung == null || sitzung.accessToken.isBlank() || sitzung.refreshToken.isBlank()) {
            return ablehnen(HttpStatus.SERVICE_UNAVAILABLE)
        }

        val subject = try {
            jwtDecoder.decode(sitzung.accessToken).subject
        } catch (_: JwtException) {
            return ablehnen(HttpStatus.UNAUTHORIZED)
        }
        if (subject != erwartetesSubject) {
            return ablehnen(HttpStatus.UNAUTHORIZED)
        }

        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(AnmeldeTokens(sitzung.accessToken, sitzung.refreshToken))
    }

    private fun ablehnen(status: HttpStatus): ResponseEntity<AnmeldeTokens> =
        ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build()

    @Synchronized
    private fun versuchErlaubt(adresse: String, kennung: String): Boolean {
        val jetzt = System.nanoTime()
        if (jetzt - fensterBeginn >= Duration.ofMinutes(1).toNanos()) {
            fensterBeginn = jetzt
            versucheGesamt = 0
            versucheProAdresse.clear()
            versucheProKennung.clear()
        }

        val adresseVersuche = versucheProAdresse.getOrDefault(adresse, 0)
        val kennungVersuche = versucheProKennung.getOrDefault(kennung, 0)
        if (versucheGesamt >= 60 || adresseVersuche >= 20 || kennungVersuche >= 8) {
            return false
        }

        versucheGesamt++
        versucheProAdresse[adresse] = adresseVersuche + 1
        versucheProKennung[kennung] = kennungVersuche + 1
        return true
    }

    class AnmeldeAnfrage(
        @field:NotBlank @field:Size(max = 255) val kennung: String,
        @field:Size(min = 1, max = 4096) val passwort: String
    )

    class AnmeldeTokens(val accessToken: String, val refreshToken: String)

    @JsonIgnoreProperties(ignoreUnknown = true)
    private class SupabaseSitzung(
        @param:JsonProperty("access_token") val accessToken: String,
        @param:JsonProperty("refresh_token") val refreshToken: String
    )
}
