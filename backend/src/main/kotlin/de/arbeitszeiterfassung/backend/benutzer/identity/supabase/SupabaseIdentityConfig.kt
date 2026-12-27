package de.arbeitszeiterfassung.backend.benutzer.identity.supabase

import de.arbeitszeiterfassung.backend.benutzer.domain.IdentityProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary

@Configuration
class SupabaseIdentityConfig {
    @Bean
    @Primary
    fun supabaseIdentityProvider(
        @Value("\${identity.supabase.basis-url}") basisUrl: String,
        @Value("\${identity.supabase.admin-api-schluessel}") adminApiSchluessel: String
    ): IdentityProvider =
        SupabaseIdentityAdapter(basisUrl, adminApiSchluessel)
}
