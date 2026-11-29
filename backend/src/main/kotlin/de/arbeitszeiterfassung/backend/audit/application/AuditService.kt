package de.arbeitszeiterfassung.backend.audit.application

import de.arbeitszeiterfassung.backend.audit.domain.AuditEreignis
import de.arbeitszeiterfassung.backend.audit.domain.AuditRepository
import de.arbeitszeiterfassung.backend.audit.domain.AuditSchreibschnittstelle
import de.arbeitszeiterfassung.backend.audit.domain.Protokolleintrag
import de.arbeitszeiterfassung.backend.zeit.domain.Zeitquelle
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class AuditService(private val repository: AuditRepository, private val zeitquelle: Zeitquelle) : AuditSchreibschnittstelle {
    @Transactional(propagation = Propagation.MANDATORY)
    override fun protokolliere(ereignis: AuditEreignis) {
        repository.speichere(Protokolleintrag(UUID.randomUUID(), zeitquelle.jetzt(), ereignis))
    }
}
