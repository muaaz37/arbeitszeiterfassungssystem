package de.arbeitszeiterfassung.backend.audit.persistence.jpa

import de.arbeitszeiterfassung.backend.audit.domain.AuditRepository
import de.arbeitszeiterfassung.backend.audit.domain.Protokolleintrag
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Repository

@Repository
class AuditJpaAdapter(private val entityManager: EntityManager) : AuditRepository {
    override fun speichere(eintrag: Protokolleintrag) {
        val daten = eintrag.ereignis
        entityManager.persist(ProtokolleintragJpaEntity(
            eintrag.id, eintrag.zeitpunkt, daten.benutzerId, daten.aktion.name,
            daten.objekttyp, daten.objektId, daten.altwerte?.toMap(), daten.neuwerte?.toMap()
        ))
        entityManager.flush()
    }
}
