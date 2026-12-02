package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.DoctorRoundAddendum;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorRoundAddendumRepository extends JpaRepository<DoctorRoundAddendum, UUID> {

    List<DoctorRoundAddendum> findByRoundIdInOrderByAddedAtAsc(Collection<UUID> roundIds);
}
