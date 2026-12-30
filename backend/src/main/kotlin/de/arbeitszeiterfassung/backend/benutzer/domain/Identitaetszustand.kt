package de.arbeitszeiterfassung.backend.benutzer.domain

data class Identitaetszustand(
    val identitaetsId: String,
    val email: String?,
    val aktiv: Boolean,
)
