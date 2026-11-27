package com.tattvamedha.moms.hospital.repository;

import com.tattvamedha.moms.hospital.entity.Bed;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BedRepository extends JpaRepository<Bed, UUID> {

    List<Bed> findAllByRoomIdOrderByBedNumberAsc(UUID id);

    /**
     * Paged, filtered list for one parent. {@code q} is an already-lowercased {@code %term%} pattern or empty;
     * {@code active} is null for "all".
     */
    @Query("""
            select e from Bed e
            where e.room.id = :parentId
              and (:active is null or e.active = :active)
              and (:q = '' or lower(e.bedNumber) like :q or lower(e.bedType) like :q)
            """)
    Page<Bed> search(@Param("parentId") UUID parentId, @Param("active") Boolean active, @Param("q") String q, Pageable pageable);

    /** Row lock used by permanent deletion so two administrators cannot delete or re-parent the same record at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Bed e where e.id = :id")
    Optional<Bed> lockById(@Param("id") UUID id);
    long countByRoomId(UUID roomId);
}
