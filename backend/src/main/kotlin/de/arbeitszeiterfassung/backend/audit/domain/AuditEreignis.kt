package de.arbeitszeiterfassung.backend.audit.domain

import java.time.Instant
import java.util.UUID

enum class AuditAktion {
    BENUTZER_ANGELEGT, BENUTZER_EMAIL_GEAENDERT, BENUTZER_AKTIVIERT, BENUTZER_DEAKTIVIERT,
    ROLLE_ZUGEWIESEN, ROLLE_ENTZOGEN, KEYCLOAK_STATUS_ABGLEICH_FEHLGESCHLAGEN,
    IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN
}

data class AuditEreignis(
    val benutzerId: UUID,
    val aktion: AuditAktion,
    val objekttyp: String,
    val objektId: String,
    val altwerte: Map<String, String>? = null,
    val neuwerte: Map<String, String>? = null
) {
    init {
        require(objekttyp == "BENUTZER")
        UUID.fromString(objektId)
        val erlaubteFelder = when (aktion) {
            AuditAktion.BENUTZER_ANGELEGT -> setOf("kennung", "email", "aktiv", "mitarbeiterId", "rollen")
            AuditAktion.BENUTZER_EMAIL_GEAENDERT -> setOf("email")
            AuditAktion.BENUTZER_AKTIVIERT, AuditAktion.BENUTZER_DEAKTIVIERT -> setOf("aktiv")
            AuditAktion.ROLLE_ZUGEWIESEN, AuditAktion.ROLLE_ENTZOGEN -> setOf("rollen")
            AuditAktion.KEYCLOAK_STATUS_ABGLEICH_FEHLGESCHLAGEN,
            AuditAktion.IDENTITAETSSTATUS_ABGLEICH_FEHLGESCHLAGEN -> setOf("aktiv", "gewünschterStatus")
        }
        require(altwerte.orEmpty().keys.all { it in erlaubteFelder })
        require(neuwerte.orEmpty().keys.all { it in erlaubteFelder })
    }
}

data class Protokolleintrag(val id: UUID, val zeitpunkt: Instant, val ereignis: AuditEreignis)

interface AuditRepository {
    fun speichere(eintrag: Protokolleintrag)
}
