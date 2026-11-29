package de.arbeitszeiterfassung.backend.zeit.infrastructure

import de.arbeitszeiterfassung.backend.zeit.domain.Zeitquelle
import org.springframework.stereotype.Component
import java.time.Instant

@Component
class Systemzeit : Zeitquelle {
    override fun jetzt(): Instant = Instant.now()
}
