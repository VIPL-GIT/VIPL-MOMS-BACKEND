package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.InfusionEvent;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InfusionEventRepository extends JpaRepository<InfusionEvent, UUID> {

    List<InfusionEvent> findByInfusion_IdInOrderByEventAtAsc(Collection<UUID> infusionIds);

    Optional<InfusionEvent> findByTenantIdAndHospitalIdAndIdempotencyKey(UUID t, UUID h, String key);
}
