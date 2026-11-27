package com.tattvamedha.moms.administration.repository;
import com.tattvamedha.moms.administration.entity.StaffDocument;
import java.util.List; import java.util.Optional; import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StaffDocumentRepository extends JpaRepository<StaffDocument,UUID> {
 List<StaffDocument> findAllByStaffIdOrderByCreatedAtDesc(UUID staffId);
 Optional<StaffDocument> findByIdAndStaffId(UUID id,UUID staffId);
}
