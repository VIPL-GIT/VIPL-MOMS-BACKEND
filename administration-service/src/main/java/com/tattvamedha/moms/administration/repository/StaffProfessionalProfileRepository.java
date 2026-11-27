package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffProfessionalProfile;
import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffProfessionalProfileRepository extends JpaRepository<StaffProfessionalProfile,UUID> { Optional<StaffProfessionalProfile> findByStaffId(UUID staffId); }
