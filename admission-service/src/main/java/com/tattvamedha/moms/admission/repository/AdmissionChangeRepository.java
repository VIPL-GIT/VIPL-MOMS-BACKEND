package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.AdmissionChange;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdmissionChangeRepository extends JpaRepository<AdmissionChange, UUID> {

    List<AdmissionChange> findByAdmissionIdOrderByChangedAtDescFieldAsc(UUID admissionId);
}
