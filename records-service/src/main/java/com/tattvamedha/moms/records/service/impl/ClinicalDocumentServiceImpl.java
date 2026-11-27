package com.tattvamedha.moms.records.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.entity.ClinicalDocument;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.mapper.ClinicalDocumentMapper;
import com.tattvamedha.moms.records.repository.ClinicalDocumentRepository;
import com.tattvamedha.moms.records.service.ClinicalDocumentService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicalDocumentServiceImpl implements ClinicalDocumentService {

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private static final Set<String> SORTABLE = Set.of("documentDate", "createdAt");

    private final ClinicalDocumentRepository repository;
    private final ClinicalDocumentMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.records.files.FileService files;

    @Override
    @Transactional
    public ClinicalDocumentResponse create(ClinicalDocumentRequest request) {
        Scope scope = scopes.hospitalScope();
        log.info("Creating clinical document");

        ClinicalDocument entity = mapper.toEntity(request);
        entity.setTenantId(scope.tenantId());
        entity.setHospitalId(scope.hospitalId());
        applyFile(request, entity, scope, request.patientId());

        repository.save(entity);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CLINICAL_DOCUMENT_CREATED", "ClinicalDocument", entity.getId(), null, "Created");
        log.info("Clinical document created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicalDocumentResponse get(UUID id) {
        Scope scope = scopes.hospitalScope();
        return repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Clinical document"));
    }

    @Override
    @Transactional
    public ClinicalDocumentResponse update(UUID id, ClinicalDocumentRequest request) {
        Scope scope = scopes.hospitalScope();
        ClinicalDocument entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Clinical document"));

        String keptKey = entity.getStorageKey();
        String keptType = entity.getContentType();
        Long keptSize = entity.getSizeBytes();
        String keptSha = entity.getSha256();
        mapper.update(request, entity);
        if (request.fileId() == null && request.storageKey() == null) {
            // Editing the details only: the document keeps its file.
            entity.setStorageKey(keptKey);
            entity.setContentType(keptType);
            entity.setSizeBytes(keptSize);
            entity.setSha256(keptSha);
        }
        applyFile(request, entity, scope, entity.getPatientId());

        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CLINICAL_DOCUMENT_UPDATED", "ClinicalDocument", id, null, "Updated");
        log.info("Clinical document updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ClinicalDocumentResponse> list(UUID patientId, DocumentType documentType, UUID encounterId, RecordStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "documentDate,desc");
        var spec = Specs.<ClinicalDocument>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId), Specs.eq("documentType", documentType), Specs.eq("encounterId", encounterId), Specs.eq("status", status), Specs.search(q, "title"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(repository, cappedEntityManager, ClinicalDocument.class, spec, pageable, mapper::toResponse);
    }

    @Override
    @Transactional
    public ClinicalDocumentResponse changeStatus(UUID id, ClinicalDocumentStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        ClinicalDocument entity = repository.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Clinical document"));
        var previous = entity.getStatus();
        entity.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "CLINICAL_DOCUMENT_STATUS_CHANGED", "ClinicalDocument", id, null,
                "Status " + previous + " -> " + request.status());
        log.info("Clinical document status changed id={} from={} to={}", id, previous, request.status());
        return mapper.toResponse(entity);
    }

    /**
     * The document's file: one uploaded to the central store (preferred; its stored type, size and checksum are
     * used), or the storage fields given directly by older callers.
     */
    private void applyFile(ClinicalDocumentRequest request, ClinicalDocument entity, Scope scope, java.util.UUID patientId) {
        if (request.fileId() != null) {
            var file = files.attach(request.fileId(), "PATIENT_DOCUMENT", patientId, scope);
            entity.setStorageKey("file:" + file.id());
            entity.setContentType(file.contentType());
            entity.setSizeBytes(file.sizeBytes());
            entity.setSha256(file.checksum());
            files.setConfidential(file.id(), entity.isConfidential());
        } else if (entity.getStorageKey() == null || entity.getContentType() == null || entity.getSizeBytes() == null
                || entity.getSha256() == null) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("DOCUMENT_FILE_REQUIRED",
                    "Please attach the document file.");
        } else if (entity.getStorageKey().startsWith("file:")) {
            files.setConfidential(java.util.UUID.fromString(entity.getStorageKey().substring(5)), entity.isConfidential());
        }
    }
}
