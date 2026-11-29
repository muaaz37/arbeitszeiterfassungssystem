package de.arbeitszeiterfassung.backend.audit.domain

interface AuditSchreibschnittstelle {
    fun protokolliere(ereignis: AuditEreignis)
}
