package de.arbeitszeiterfassung.backend.benutzer.domain

interface IdentityProvider {

    fun legeIdentitaetAn(kennung: String, email: String): String

    fun aendereEmail(identitaetsId: String, email: String)

    fun aktiviereIdentitaet(identitaetsId: String)

    fun deaktiviereIdentitaet(identitaetsId: String)

    fun leseIdentitaetszustand(identitaetsId: String): Identitaetszustand

    fun loescheIdentitaet(identitaetsId: String)

    fun erzeugeEinladungstoken(identitaetsId: String, email: String): String =
        throw IdentityProviderFehler("Der Identitätsanbieter unterstützt keine Einladungen.")
}
