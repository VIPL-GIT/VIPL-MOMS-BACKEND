package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleReferralEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeleReferralEventRepository extends JpaRepository<TeleReferralEvent, UUID> {

    List<TeleReferralEvent> findByReferralIdOrderByOccurredAtAsc(UUID referralId);
}
