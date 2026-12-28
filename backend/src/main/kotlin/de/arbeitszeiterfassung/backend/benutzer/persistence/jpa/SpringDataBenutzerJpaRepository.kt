package de.arbeitszeiterfassung.backend.benutzer.persistence.jpa

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import java.util.UUID

interface SpringDataBenutzerJpaRepository : JpaRepository<BenutzerJpaEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BenutzerJpaEntity b where b.id = :id")
    fun findeGesperrt(id: UUID): BenutzerJpaEntity?

    fun existsByKennung(kennung: String): Boolean
    fun existsByMitarbeiterId(mitarbeiterId: UUID): Boolean

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BenutzerJpaEntity b set b.aktiv = :aktiv where b.id = :id")
    fun aktualisiereStatus(id: UUID, aktiv: Boolean): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BenutzerJpaEntity b set b.email = :email where b.id = :id")
    fun aktualisiereEmail(id: UUID, email: String): Int

    @EntityGraph(attributePaths = ["rollen"])
    fun findAllByOrderByKennungAsc(): List<BenutzerJpaEntity>

    @EntityGraph(attributePaths = ["rollen"])
    fun findBySupabaseUserId(supabaseUserId: UUID): BenutzerJpaEntity?

    @EntityGraph(attributePaths = ["rollen"])
    fun findByKennung(kennung: String): BenutzerJpaEntity?
}
