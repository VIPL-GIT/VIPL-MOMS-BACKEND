package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.entity.SecurityEvent;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.repository.SecurityEventRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SecurityEventServiceImpl implements SecurityEventService {
    private static final Logger log =
            LoggerFactory.getLogger(SecurityEventServiceImpl.class);

    private final SecurityEventRepository repository;

    public SecurityEventServiceImpl(
            SecurityEventRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            UUID userId,
            SecurityEventType type,
            SecurityEventSeverity severity,
            String description,
            ClientRequestMetadata metadata) {
        SecurityEvent event = new SecurityEvent();
        event.setUserAccountId(userId);
        event.setEventType(type);
        event.setSeverity(severity);
        event.setDescription(description);

        if (metadata != null) {
            event.setIpAddress(metadata.ipAddress());
            event.setDeviceHash(metadata.deviceHash());
            event.setCorrelationId(metadata.correlationId());
        }

        repository.save(event);

        log.info(
                "Security event recorded type={} severity={} userId={}",
                type,
                severity,
                userId);
    }
}
