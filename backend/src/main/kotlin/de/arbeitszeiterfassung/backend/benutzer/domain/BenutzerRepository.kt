package de.arbeitszeiterfassung.backend.benutzer.domain

import java.util.UUID

interface BenutzerRepository {

    fun speichere(benutzer: Benutzer): Benutzer

    fun existiertKennung(kennung: String): Boolean

    fun existiertMitarbeiterzuordnung(mitarbeiterId: UUID): Boolean

    fun aktualisiereStatus(benutzerId: UUID, aktiv: Boolean): Boolean

    fun aktualisiereEmail(benutzerId: UUID, email: String): Boolean

    fun findeAlle(): List<Benutzer>

    fun findeNachIdGesperrt(benutzerId: UUID): Benutzer?

    fun findeNachId(benutzerId: UUID): Benutzer?

    fun findeNachSupabaseUserId(supabaseUserId: UUID): Benutzer?

    fun findeNachKennung(kennung: String): Benutzer?
}
