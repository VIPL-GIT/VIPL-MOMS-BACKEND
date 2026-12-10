package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleReferralAttachment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeleReferralAttachmentRepository extends JpaRepository<TeleReferralAttachment, UUID> {

    List<TeleReferralAttachment> findByReferralIdAndRemovedAtIsNullOrderByCreatedAtAsc(UUID referralId);

    Optional<TeleReferralAttachment> findByIdAndReferralIdAndRemovedAtIsNull(UUID id, UUID referralId);

    boolean existsByFileId(UUID fileId);
}
