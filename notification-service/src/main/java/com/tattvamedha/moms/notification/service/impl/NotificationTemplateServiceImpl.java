package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.dto.CreateTemplateRequest;
import com.tattvamedha.moms.notification.dto.TemplateResponse;
import com.tattvamedha.moms.notification.dto.UpdateTemplateRequest;
import com.tattvamedha.moms.notification.entity.NotificationTemplate;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import com.tattvamedha.moms.notification.exception.ResourceNotFoundException;
import com.tattvamedha.moms.notification.exception.ResourceInUseException;
import com.tattvamedha.moms.notification.mapper.TemplateMapper;
import com.tattvamedha.moms.notification.repository.NotificationTemplateRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import com.tattvamedha.moms.notification.service.NotificationTemplateService;
import com.tattvamedha.moms.notification.util.CurrentActorService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class NotificationTemplateServiceImpl implements NotificationTemplateService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NotificationTemplateServiceImpl.class);
    private final NotificationTemplateRepository repository;
    private final TemplateMapper mapper;
    private final NotificationProperties properties;
    private final CurrentActorService actorService;
    private final AuditService auditService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public NotificationTemplateServiceImpl(NotificationTemplateRepository repository,
                                           TemplateMapper mapper,
                                           NotificationProperties properties,
                                           CurrentActorService actorService,
                                           AuditService auditService,
                                           org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.repository = repository;
        this.mapper = mapper;
        this.properties = properties;
        this.actorService = actorService;
        this.auditService = auditService;
    }

    @Override
    public TemplateResponse create(CreateTemplateRequest request) {
        actorService.assertWriteScope(request.tenantId(), request.hospitalId());
        validateTemplate(request.channel(), request.subjectTemplate(), request.bodyTemplate());
        String code = normalizeCode(request.code());
        String locale = normalizeLocale(request.locale());
        NotificationTemplate template = new NotificationTemplate();
        template.setTenantId(request.tenantId());
        template.setHospitalId(request.hospitalId());
        template.setCode(code);
        template.setNotificationType(request.type());
        template.setChannel(request.channel());
        template.setLocale(locale);
        template.setSubjectTemplate(request.subjectTemplate());
        template.setBodyTemplate(request.bodyTemplate());
        template.setContentType(request.contentType());
        template.setProviderTemplateId(request.providerTemplateId());
        template.setActive(request.active());
        template.setVersionNumber(repository.findMaxVersion(code, request.channel(), locale,
                request.tenantId(), request.hospitalId()) + 1);
        template.setCreatedBy(actorService.actor());
        if (template.isActive()) deactivateSiblings(template);
        template = repository.save(template);
        auditService.record(null, null, AuditAction.TEMPLATE_CREATED, actorService.actor(), MDC.get("correlationId"),
                java.util.Map.of("templateId", template.getId().toString(), "code", code, "channel", request.channel().name()));
        return mapper.toResponse(template);
    }

    @Override
    public TemplateResponse update(UUID id, UpdateTemplateRequest request) {
        NotificationTemplate current = find(id);
        actorService.assertWriteScope(current.getTenantId(), current.getHospitalId());
        validateTemplate(current.getChannel(), request.subjectTemplate(), request.bodyTemplate());
        NotificationTemplate next = new NotificationTemplate();
        next.setTenantId(current.getTenantId());
        next.setHospitalId(current.getHospitalId());
        next.setCode(current.getCode());
        next.setNotificationType(current.getNotificationType());
        next.setChannel(current.getChannel());
        next.setLocale(current.getLocale());
        next.setSubjectTemplate(request.subjectTemplate());
        next.setBodyTemplate(request.bodyTemplate());
        next.setContentType(request.contentType());
        next.setProviderTemplateId(request.providerTemplateId());
        next.setActive(request.active());
        next.setVersionNumber(repository.findMaxVersion(current.getCode(), current.getChannel(), current.getLocale(),
                current.getTenantId(), current.getHospitalId()) + 1);
        next.setCreatedBy(actorService.actor());
        current.setActive(false);
        repository.save(current);
        if (next.isActive()) deactivateSiblings(next);
        return mapper.toResponse(repository.save(next));
    }

    @Override
    @Transactional(readOnly = true)
    public TemplateResponse get(UUID id) {
        NotificationTemplate template = find(id);
        actorService.assertScope(template.getTenantId(), template.getHospitalId());
        return mapper.toResponse(template);
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<TemplateResponse> list(String code, NotificationType type, NotificationChannel channel,
                                      int page, int size) {
        // Scope is applied in the query, so counts and pages are correct for every caller.
        UUID tenantId = actorService.isPlatformAdmin() ? null : actorService.tenantClaim().orElse(null);
        UUID hospitalId = actorService.isPlatformAdmin() ? null : actorService.claimUuid("hospitalId").orElse(null);
        String q = code == null || code.isBlank() ? "" : "%" + normalizeCode(code).toLowerCase(java.util.Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var order = org.springframework.data.domain.Sort.by("code").ascending()
                .and(org.springframework.data.domain.Sort.by("channel").ascending())
                .and(org.springframework.data.domain.Sort.by("versionNumber").descending());
        return com.tattvamedha.moms.common.api.PageResponse.of(repository.search(tenantId, hospitalId, type, channel, q, com.tattvamedha.moms.common.api.PageRequests.bounded(page, size, order)),
                mapper::toResponse);
    }

    @Override
    public TemplateResponse activate(UUID id) {
        NotificationTemplate template = find(id);
        actorService.assertWriteScope(template.getTenantId(), template.getHospitalId());
        deactivateSiblings(template);
        template.setActive(true);
        template = repository.save(template);
        auditService.record(null, null, AuditAction.TEMPLATE_ACTIVATED, actorService.actor(), MDC.get("correlationId"),
                java.util.Map.of("templateId", template.getId().toString()));
        return mapper.toResponse(template);
    }

    @Override
    public TemplateResponse deactivate(UUID id) {
        NotificationTemplate template = find(id);
        actorService.assertWriteScope(template.getTenantId(), template.getHospitalId());
        template.setActive(false);
        template = repository.save(template);
        auditService.record(null, null, AuditAction.TEMPLATE_DEACTIVATED, actorService.actor(), MDC.get("correlationId"),
                java.util.Map.of("templateId", template.getId().toString()));
        return mapper.toResponse(template);
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationTemplate resolve(String requestedCode, NotificationType type, NotificationChannel channel,
                                        String requestedLocale, UUID tenantId, UUID hospitalId) {
        String code = requestedCode == null || requestedCode.isBlank() ? type.defaultTemplateCode() : normalizeCode(requestedCode);
        List<String> locales = new ArrayList<>();
        if (requestedLocale != null && !requestedLocale.isBlank()) locales.add(normalizeLocale(requestedLocale));
        if (!locales.contains(properties.getDefaultLocale())) locales.add(properties.getDefaultLocale());
        if (!locales.contains("en-IN")) locales.add("en-IN");
        if (!locales.contains("en")) locales.add("en");
        for (String locale : locales) {
            var candidates = repository.findCandidates(code, channel, locale, tenantId, hospitalId, PageRequest.of(0, 1));
            if (!candidates.isEmpty()) return candidates.get(0);
        }
        throw new ResourceNotFoundException("No active message template is set up for this notification.");
    }

    private NotificationTemplate find(UUID id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("We couldn't find this message template."));
    }

    private void deactivateSiblings(NotificationTemplate target) {
        List<NotificationTemplate> siblings = repository.findByCodeAndChannelOrderByVersionNumberDesc(target.getCode(), target.getChannel());
        for (NotificationTemplate sibling : siblings) {
            if (!sibling.getId().equals(target.getId()) && sibling.isActive()
                    && Objects.equals(sibling.getTenantId(), target.getTenantId())
                    && Objects.equals(sibling.getHospitalId(), target.getHospitalId())
                    && sibling.getLocale().equals(target.getLocale())) {
                sibling.setActive(false);
            }
        }
        repository.saveAll(siblings);
    }

    private void validateTemplate(NotificationChannel channel, String subject, String body) {
        if (body == null || body.isBlank()) {
            throw new NotificationValidationException("TEMPLATE_BODY_REQUIRED", "Template body is required");
        }
        if (channel == NotificationChannel.PUSH) {
            // Push text is visible on lock screens: only non-clinical placeholders, short text.
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{\\{\\s*([A-Za-z0-9_]+)\\s*}}")
                    .matcher((subject == null ? "" : subject) + " " + body);
            while (m.find()) {
                if (!com.tattvamedha.moms.notification.util.PushPayloadPolicy.ALLOWED.contains(m.group(1))) {
                    throw new NotificationValidationException("PUSH_TEMPLATE_PRIVATE_FIELD",
                            "Push messages can only use " + String.join(", ", new java.util.TreeSet<>(
                                    com.tattvamedha.moms.notification.util.PushPayloadPolicy.ALLOWED))
                                    + ". '" + m.group(1) + "' could reveal private details on a lock screen.");
                }
            }
            if (body.length() > 240 || (subject != null && subject.length() > 100)) {
                throw new NotificationValidationException("PUSH_TEMPLATE_TOO_LONG",
                        "Push title must be at most 100 characters and text at most 240.");
            }
        }
        if (channel == NotificationChannel.EMAIL && (subject == null || subject.isBlank())) {
            throw new NotificationValidationException("EMAIL_SUBJECT_REQUIRED", "Email template subject is required");
        }
    }

    private String normalizeCode(String code) { return code.trim().toUpperCase(Locale.ROOT); }
    private String normalizeLocale(String locale) { return locale.trim().replace('_', '-'); }

    @Override
    @Transactional
    public void delete(UUID id) {
        log.info("Permanent deletion requested type=notification template id={}", id);
        NotificationTemplate template = repository.lockForDelete(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification template not found. It may already have been deleted."));
        actorService.assertWriteScope(template.getTenantId(), template.getHospitalId());
        if (template.isActive()) {
            log.warn("Template deletion blocked: active id={}", id);
            throw new ResourceInUseException("DEACTIVATE_BEFORE_DELETE", "Deactivate this template before deleting it permanently.");
        }
        Boolean used = jdbc.queryForObject("select exists(select 1 from notification_deliveries where template_id = ?)", Boolean.class, id);
        if (Boolean.TRUE.equals(used)) {
            log.warn("Template deletion blocked: used for deliveries id={}", id);
            throw new ResourceInUseException("TEMPLATE_IN_USE",
                    "This template cannot be deleted because notifications were sent with it. Keep it deactivated instead.");
        }
        repository.delete(template);
        repository.flush();
        auditService.record(null, null, AuditAction.TEMPLATE_DELETED, actorService.actor(), MDC.get("correlationId"),
                java.util.Map.of("templateId", id.toString(), "code", template.getCode()));
        log.info("Notification template deleted id={} code={}", id, template.getCode());
    }
}
