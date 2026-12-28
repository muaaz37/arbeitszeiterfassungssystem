package de.arbeitszeiterfassung.backend.security

import de.arbeitszeiterfassung.backend.benutzer.api.BenutzerFehlerResponse
import de.arbeitszeiterfassung.backend.benutzer.application.BenutzerBerechtigungsService
import de.arbeitszeiterfassung.backend.benutzer.application.BenutzerBerechtigungsService.Companion.BENUTZER_VERWALTEN
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.http.HttpMethod
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.SecurityFilterChain
import tools.jackson.databind.ObjectMapper
import org.springframework.security.web.access.intercept.RequestAuthorizationContext

@Configuration
class SecurityConfig(private val berechtigungsService: BenutzerBerechtigungsService) {
    private fun kontozugriff(berechtigung: String? = null) =
        AuthorizationManager<RequestAuthorizationContext> { authentication, _ ->
            val jwt = authentication.get() as? JwtAuthenticationToken
            if (jwt == null || !jwt.isAuthenticated) return@AuthorizationManager AuthorizationDecision(false)

            val subject = jwt.token.subject
            if (subject.isNullOrBlank()) throw InvalidBearerTokenException("Subject fehlt")
            val rechte = berechtigungsService.berechtigungenFuerAktivesSubject(subject)
            AuthorizationDecision(rechte != null && (berechtigung == null || berechtigung in rechte))
        }

    @Bean
    fun securityFilterChain(http: HttpSecurity, mapper: ObjectMapper): SecurityFilterChain {
        val verwaltung = PathPatternRequestMatcher.withDefaults().matcher("/api/v1/benutzer/**")
        val bearerEinstieg = BearerTokenAuthenticationEntryPoint()
        val bearerZugriff = BearerTokenAccessDeniedHandler()

        fun fehler(response: HttpServletResponse, code: String, message: String) {
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            mapper.writeValue(response.outputStream, BenutzerFehlerResponse(code, message, response.status))
        }
        http {
            sessionManagement { sessionCreationPolicy = SessionCreationPolicy.STATELESS }
            csrf { disable() }
            authorizeHttpRequests {
                authorize(HttpMethod.GET, "/actuator/health", permitAll)
                authorize(HttpMethod.POST, "/api/v1/auth/login", permitAll)
                authorize(verwaltung, kontozugriff(BENUTZER_VERWALTEN))
                authorize(anyRequest, kontozugriff())
            }
            oauth2ResourceServer {
                jwt { }
                authenticationEntryPoint = AuthenticationEntryPoint { request, response, exception ->
                    bearerEinstieg.commence(request, response, exception)
                    if (verwaltung.matches(request)) {
                        fehler(response, "ANMELDUNG_ERFORDERLICH", "Für diesen Aufruf ist ein gültiges Zugriffstoken erforderlich.")
                    }
                }
                accessDeniedHandler = AccessDeniedHandler { request, response, exception ->
                    bearerZugriff.handle(request, response, exception)
                    if (verwaltung.matches(request)) {
                        fehler(response, "ZUGRIFF_VERWEIGERT", "Für diesen Aufruf fehlt die Berechtigung.")
                    }
                }
            }
        }
        return http.build()
    }
}
