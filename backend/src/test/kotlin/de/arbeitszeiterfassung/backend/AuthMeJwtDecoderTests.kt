package de.arbeitszeiterfassung.backend

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpServer
import de.arbeitszeiterfassung.backend.benutzer.domain.BenutzerRepository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.net.InetSocketAddress
import java.time.Instant
import java.util.Date
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgreSqlTestConfiguration::class)
class AuthMeJwtDecoderTests @Autowired constructor(
    private val mockMvc: MockMvc,
    private val benutzerRepository: BenutzerRepository
) {
    companion object {
        private val key = ECKeyGenerator(Curve.P_256).keyID("test-key").generate()
        private val issuerServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/keys") { exchange ->
                val body = JWKSet(key.toPublicJWK()).toString().toByteArray()
                exchange.responseHeaders.set("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }
        private val issuer = "http://127.0.0.1:${issuerServer.address.port}"

        @JvmStatic
        @DynamicPropertySource
        fun configureIssuer(registry: DynamicPropertyRegistry) {
            registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri") { issuer }
            registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri") { "$issuer/keys" }
        }

        @JvmStatic
        @AfterAll
        fun stopIssuer() {
            issuerServer.stop(0)
        }
    }

    private fun signedToken(
        issuedAt: Instant,
        expiresAt: Instant?,
        subject: String = UUID.randomUUID().toString(),
        audience: String = "authenticated",
        tokenIssuer: String = issuer,
        signingKey: ECKey = key,
        role: String = "authenticated",
        sessionId: String? = UUID.randomUUID().toString(),
        anonymous: Boolean? = false
    ): String {
        val claims = JWTClaimsSet.Builder()
            .issuer(tokenIssuer)
            .audience(audience)
            .subject(subject)
            .claim("role", role)
            .issueTime(Date.from(issuedAt))
            .apply {
                if (sessionId != null) claim("session_id", sessionId)
                if (anonymous != null) claim("is_anonymous", anonymous)
                if (expiresAt != null) expirationTime(Date.from(expiresAt))
            }
            .build()
        val header = JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.keyID).build()
        val token = SignedJWT(header, claims)
        token.sign(ECDSASigner(signingKey))
        return token.serialize()
    }

    @Test
    fun `Deaktivierung sperrt beim naechsten Aufruf dasselbe gueltige Zugriffstoken`() {
        val konto = benutzerRepository.speichereAktivesTestkonto()
        val now = Instant.now()
        val token = signedToken(now.minusSeconds(600), now.plusSeconds(300), subject = konto.supabaseSubject)
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isOk() }
            jsonPath("$.subject") { value(konto.supabaseSubject) }
            jsonPath("$.username") { value(konto.kennung) }
        }

        benutzerRepository.speichere(konto.copy(aktiv = false))
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isForbidden() }
        }
    }

    @Test
    fun `Decoder weist ein seit fünf Minuten abgelaufenes Zugriffstoken ab`() {
        val now = Instant.now()
        val token = signedToken(now.minusSeconds(600), now.minusSeconds(300))
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `Decoder weist ein Token für eine andere API ab`() {
        val now = Instant.now()
        val token = signedToken(
            issuedAt = now.minusSeconds(600),
            expiresAt = now.plusSeconds(300),
            audience = "andere-api"
        )
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `Decoder weist ein Token mit abweichendem Aussteller ab`() {
        val now = Instant.now()
        val token = signedToken(
            issuedAt = now.minusSeconds(600),
            expiresAt = now.plusSeconds(300),
            tokenIssuer = "$issuer/anderer-realm"
        )
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `Decoder weist ein Token mit ungültiger Signatur ab`() {
        val now = Instant.now()
        val token = signedToken(
            issuedAt = now.minusSeconds(600),
            expiresAt = now.plusSeconds(300),
            signingKey = ECKeyGenerator(Curve.P_256).generate()
        )
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `Verwaltungsendpunkt beantwortet ungueltiges Token im API-Fehlerformat`() {
        mockMvc.get("/api/v1/benutzer") {
            header(HttpHeaders.AUTHORIZATION, "Bearer kein-jwt")
        }.andExpect {
            status { isUnauthorized() }
            header { exists(HttpHeaders.WWW_AUTHENTICATE) }
            jsonPath("$.code") { value("ANMELDUNG_ERFORDERLICH") }
            jsonPath("$.status") { value(401) }
        }
    }

    @Test
    fun `Decoder weist ein unlesbares Zugriffstoken ab`() {
        mockMvc.get("/api/v1/auth/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer kein-jwt")
        }.andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `Decoder weist ungueltige Supabase Sitzungsclaims ab`() {
        val konto = benutzerRepository.speichereAktivesTestkonto()
        val jetzt = Instant.now()
        val ausgestellt = jetzt.minusSeconds(60)
        val ablauf = jetzt.plusSeconds(300)
        val subject = konto.supabaseSubject

        val tokens = mapOf(
            "ungültiges Subject" to signedToken(ausgestellt, ablauf, subject = "1-1-1-1-1"),
            "fehlende Ablaufzeit" to signedToken(ausgestellt, null, subject),
            "fehlende Sitzungs-ID" to signedToken(ausgestellt, ablauf, subject, sessionId = null),
            "ungültige Sitzungs-ID" to signedToken(ausgestellt, ablauf, subject, sessionId = "ungueltig"),
            "technische Rolle" to signedToken(ausgestellt, ablauf, subject, role = "service_role"),
            "anonyme Sitzung" to signedToken(ausgestellt, ablauf, subject, anonymous = true),
            "fehlender Anonymitätsclaim" to signedToken(ausgestellt, ablauf, subject, anonymous = null)
        )

        for ((fall, token) in tokens) {
            org.junit.jupiter.api.Assertions.assertEquals(
                401,
                mockMvc.get("/api/v1/auth/me") {
                    header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                }.andReturn().response.status,
                fall
            )
        }
    }
}
