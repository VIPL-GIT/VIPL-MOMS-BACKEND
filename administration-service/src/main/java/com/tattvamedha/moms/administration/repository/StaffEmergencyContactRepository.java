package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffEmergencyContact;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffEmergencyContactRepository extends JpaRepository<StaffEmergencyContact,UUID> {
 List<StaffEmergencyContact> findAllByStaffIdOrderByPrimaryContactDescContactNameAsc(UUID staffId);
 Optional<StaffEmergencyContact> findByIdAndStaffId(UUID id,UUID staffId);
}
