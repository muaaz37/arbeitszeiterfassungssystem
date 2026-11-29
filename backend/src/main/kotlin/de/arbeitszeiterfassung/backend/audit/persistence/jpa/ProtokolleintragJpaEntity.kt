package de.arbeitszeiterfassung.backend.audit.persistence.jpa

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.Immutable
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Immutable
@Table(name = "protokolleintrag")
class ProtokolleintragJpaEntity(
    @Id @Column(name = "protokolleintrag_id") val id: UUID,
    @Column(nullable = false) val zeitpunkt: Instant,
    @Column(name = "benutzer_id", nullable = false) val benutzerId: UUID,
    @Column(nullable = false) val aktion: String,
    @Column(nullable = false) val objekttyp: String,
    @Column(name = "objekt_id", nullable = false) val objektId: String,
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") val altwerte: Map<String, String>?,
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb") val neuwerte: Map<String, String>?
)
