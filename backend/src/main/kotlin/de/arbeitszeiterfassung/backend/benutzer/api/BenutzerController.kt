package de.arbeitszeiterfassung.backend.benutzer.api

import com.fasterxml.jackson.annotation.JsonProperty
import de.arbeitszeiterfassung.backend.benutzer.application.BenutzerEinladungsService
import de.arbeitszeiterfassung.backend.benutzer.application.BenutzerService
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.JsonNode
import java.util.UUID

data class BenutzerAnlageRequest(
    @field:NotBlank
    @field:Size(max = 255)
    @field:Pattern(regexp = "[^@]*", message = "Die Benutzerkennung darf kein @ enthalten.")
    val kennung: String,
    @field:NotBlank @field:Email @field:Size(max = 255) val email: String,
    val mitarbeiterId: UUID
)

class StatusAenderungRequest(@JsonProperty("aktiv") wert: JsonNode) {
    init {
        require(wert.isBoolean) { "aktiv muss ein JSON-Boolean sein" }
    }
    val aktiv: Boolean = wert.booleanValue()
}

data class EmailAenderungRequest(@field:NotBlank @field:Email @field:Size(max = 255) val email: String)

data class BenutzerAnlageResponse(val id: UUID, val einladungVersendet: Boolean)

data class BenutzerListenEintrag(
    val id: UUID,
    val kennung: String,
    val email: String,
    val aktiv: Boolean,
    val mitarbeiterId: UUID,
    val rollen: List<String>
)

@RestController
@RequestMapping("/api/v1/benutzer")
class BenutzerController(
    private val benutzerService: BenutzerService,
    private val einladungen: BenutzerEinladungsService
) {
    @PatchMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun aendereStatus(@PathVariable id: UUID, @RequestBody anfrage: StatusAenderungRequest) {
        benutzerService.aendereStatus(id, anfrage.aktiv)
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun aendereEmail(@PathVariable id: UUID, @Valid @RequestBody anfrage: EmailAenderungRequest) {
        benutzerService.aendereEmail(id, anfrage.email)
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun anlegen(@Valid @RequestBody anfrage: BenutzerAnlageRequest): BenutzerAnlageResponse {
        val id = benutzerService.legeAn(anfrage.kennung.trim(), anfrage.email, anfrage.mitarbeiterId)
        return BenutzerAnlageResponse(id, einladungen.sendeNachAnlage(id))
    }

    @PostMapping("/{id}/einladung")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun sendeEinladung(@PathVariable id: UUID) {
        einladungen.sende(id)
    }

    @GetMapping
    fun liste(): List<BenutzerListenEintrag> = benutzerService.listeBenutzer().map { konto ->
        BenutzerListenEintrag(
            id = konto.id,
            kennung = konto.kennung,
            email = konto.email,
            aktiv = konto.aktiv,
            mitarbeiterId = konto.mitarbeiterId,
            rollen = konto.rollen.map { it.bezeichnung }.sorted()
        )
    }
}
