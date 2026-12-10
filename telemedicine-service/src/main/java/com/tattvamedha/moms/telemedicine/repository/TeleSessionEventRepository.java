package com.tattvamedha.moms.telemedicine.repository;

import com.tattvamedha.moms.telemedicine.entity.TeleSessionEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeleSessionEventRepository extends JpaRepository<TeleSessionEvent, UUID> {

    List<TeleSessionEvent> findBySessionIdOrderByOccurredAtAsc(UUID sessionId);
}
