package de.arbeitszeiterfassung.backend.benutzer.domain

interface IdentityProvider {

    fun legeIdentitaetAn(kennung: String, email: String): String

    fun aendereEmail(keycloakId: String, email: String)

    fun aktiviereIdentitaet(keycloakId: String)

    fun deaktiviereIdentitaet(keycloakId: String)

    fun leseIdentitaetszustand(keycloakId: String): Identitaetszustand

    fun loescheIdentitaet(keycloakId: String)

    fun erzeugeEinladungstoken(identitaetsId: String, email: String): String =
        throw IdentityProviderFehler("Der Identitätsanbieter unterstützt keine Einladungen.")
}
