package de.arbeitszeiterfassung.backend.zeit.domain

import java.time.Instant

fun interface Zeitquelle {
    fun jetzt(): Instant
}
