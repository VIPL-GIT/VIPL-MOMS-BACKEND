package com.tattvamedha.moms.treatment.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.EncounterDetail;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.MedicationStatus;
import com.tattvamedha.moms.treatment.dto.NursingCareDtos.InfusionView;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.ProcedureStudy;
import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import com.tattvamedha.moms.treatment.repository.EncounterRepository;
import com.tattvamedha.moms.treatment.repository.ProcedureStudyRepository;
import com.tattvamedha.moms.treatment.service.EncounterService;
import com.tattvamedha.moms.treatment.service.impl.MedicationStatusService;
import com.tattvamedha.moms.treatment.service.impl.NursingCareService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Phase 23 (records-service only): the clinical record of one OPD encounter, or of every encounter of one admission
 * with its medicines (order / pharmacy / nursing status) and infusions, for a visit or discharge summary. Only
 * verified procedure reports carry findings.
 */
@RestController
@RequestMapping("/api/v1/treatments/internal/summary-source")
public class InternalSummarySourceController {

    private final EncounterService encounters;
    private final EncounterRepository encounterRepository;
    private final ProcedureStudyRepository studies;
    private final MedicationStatusService medications;
    private final NursingCareService nursing;
    private final ScopeResolver scopes;

    public InternalSummarySourceController(EncounterService encounters, EncounterRepository encounterRepository,
                                           ProcedureStudyRepository studies, MedicationStatusService medications,
                                           NursingCareService nursing, ScopeResolver scopes) {
        this.encounters = encounters;
        this.encounterRepository = encounterRepository;
        this.studies = studies;
        this.medications = medications;
        this.nursing = nursing;
        this.scopes = scopes;
    }

    public record Procedure(UUID id, UUID encounterId, String orderNumber, String name, String status, Instant orderedAt,
                            Instant performedAt, String performedBy, String findings, String interpretation, Instant verifiedAt,
                            String verifiedBy) {
    }

    public record EncounterSource(EncounterDetail detail, List<Procedure> procedures) {
    }

    public record AdmissionSource(List<EncounterDetail> encounters, List<Procedure> procedures, MedicationStatus medications,
                                  List<InfusionView> infusions,
                                  /* Phase 25 */ List<com.tattvamedha.moms.treatment.careteam.AdmissionProblemService.ProblemView> problems,
                                  List<com.tattvamedha.moms.treatment.careteam.ConsultationService.Consultation> consultations) {
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.careteam.AdmissionProblemService problemService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.treatment.careteam.ConsultationService consultationService;

    @GetMapping("/encounters/{encounterId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<EncounterSource> encounter(@PathVariable UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        EncounterDetail d = encounters.detail(encounterId);
        return ApiResponse.ok(new EncounterSource(d, procedures(scope, d.encounter().patientId(), Set.of(encounterId))));
    }

    @GetMapping("/admissions/{admissionId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<AdmissionSource> admission(@PathVariable UUID admissionId, @RequestParam(required = false) UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        Set<UUID> ids = new LinkedHashSet<>();
        if (encounterId != null) {
            encounterRepository.findByIdAndTenantIdAndHospitalId(encounterId, scope.tenantId(), scope.hospitalId()).ifPresent(e -> ids.add(e.getId()));
        }
        encounterRepository.findByTenantIdAndHospitalIdAndAdmissionId(scope.tenantId(), scope.hospitalId(), admissionId).stream()
                .sorted(java.util.Comparator.comparing(Encounter::getStartedAt, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .forEach(e -> ids.add(e.getId()));
        List<EncounterDetail> details = new ArrayList<>();
        UUID patientId = null;
        for (UUID id : ids) {
            EncounterDetail d = encounters.detail(id);
            patientId = d.encounter().patientId();
            details.add(d);
        }
        return ApiResponse.ok(new AdmissionSource(details, patientId == null ? List.of() : procedures(scope, patientId, ids),
                medications.medicationStatus(admissionId, encounterId), nursing.admissionCare(admissionId, encounterId).infusions(),
                problemService == null ? List.of() : problemService.all(scope, admissionId),
                consultationService == null ? List.of() : consultationService.forSummary(scope, admissionId)));
    }

    private List<Procedure> procedures(Scope scope, UUID patientId, Set<UUID> encounterIds) {
        return studies.findByTenantIdAndHospitalIdAndPatientIdOrderByOrderedAtDesc(scope.tenantId(), scope.hospitalId(), patientId).stream()
                .filter(p -> encounterIds.contains(p.getEncounterId()) && p.getStatus() != ProcedureStudyStatus.CANCELLED)
                .map(p -> {
                    boolean verified = p.getStatus() == ProcedureStudyStatus.VERIFIED;
                    return new Procedure(p.getId(), p.getEncounterId(), p.getOrderNumber(), p.getServiceName(), p.getStatus().name(),
                            p.getOrderedAt(), p.getPerformedAt(), p.getPerformedByName(), verified ? p.getFindings() : null,
                            verified ? p.getInterpretation() : null, p.getVerifiedAt(), p.getVerifiedByName());
                }).toList();
    }
}
