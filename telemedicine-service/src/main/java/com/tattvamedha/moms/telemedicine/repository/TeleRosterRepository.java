package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleRosterEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeleRosterRepository extends JpaRepository<TeleRosterEntry, UUID> {

    List<TeleRosterEntry> findByTenantIdAndHospitalIdOrderBySpecialtyAscDayOfWeekAscStartTimeAsc(UUID tenantId, UUID hospitalId);

    List<TeleRosterEntry> findByTenantIdAndHospitalIdInAndActiveTrue(UUID tenantId, java.util.Collection<UUID> hospitalIds);

    Optional<TeleRosterEntry> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}
