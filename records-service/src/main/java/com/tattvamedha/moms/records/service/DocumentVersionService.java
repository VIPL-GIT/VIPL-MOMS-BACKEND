package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.records.dto.RecordsDtos.NewDocumentVersionRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.entity.ClinicalDocument;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.mapper.ClinicalDocumentMapper;
import com.tattvamedha.moms.records.repository.ClinicalDocumentRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Clinical document versioning: corrections never overwrite; a new version supersedes the old one. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentVersionService {

    private final ClinicalDocumentRepository documents;
    private final ClinicalDocumentMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Transactional
    public ClinicalDocumentResponse newVersion(UUID documentId, NewDocumentVersionRequest r) {
        Scope scope = scopes.hospitalScope();
        ClinicalDocument old = documents.findByIdAndTenantIdAndHospitalId(documentId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Clinical document"));
        if (old.getStatus() != RecordStatus.ACTIVE) {
            throw new InvalidStateTransitionException("Only the current version of a document can be superseded.");
        }
        ClinicalDocument v = new ClinicalDocument();
        v.setTenantId(old.getTenantId());
        v.setHospitalId(old.getHospitalId());
        v.setPatientId(old.getPatientId());
        v.setEncounterId(old.getEncounterId());
        v.setDocumentType(old.getDocumentType());
        v.setSource(old.getSource());
        v.setTitle(old.getTitle());
        v.setDocumentDate(old.getDocumentDate());
        v.setExternalFacility(old.getExternalFacility());
        v.setConfidential(old.isConfidential());
        v.setStorageKey(r.storageKey());
        v.setContentType(r.contentType());
        v.setSizeBytes(r.sizeBytes());
        v.setSha256(r.sha256());
        v.setVersionNumber(old.getVersionNumber() + 1);
        v.setSupersedesId(old.getId());
        v.setStatus(RecordStatus.ACTIVE);
        old.setStatus(RecordStatus.INACTIVE);
        documents.save(v);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "DOCUMENT_VERSIONED",
                "ClinicalDocument", v.getId(), v.getPatientId(), "Supersedes " + old.getId() + ": " + r.reason());
        log.info("Document versioned old={} new={} version={}", old.getId(), v.getId(), v.getVersionNumber());
        return mapper.toResponse(v);
    }
}
