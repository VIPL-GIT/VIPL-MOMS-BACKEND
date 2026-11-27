package com.tattvamedha.moms.records.service.impl;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckMedicine;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckRequest;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckResult;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyConflict;
import com.tattvamedha.moms.records.dto.RecordsDtos.PatientSafetySummary;
import com.tattvamedha.moms.records.entity.ClinicalAlert;
import com.tattvamedha.moms.records.entity.PatientAllergy;
import com.tattvamedha.moms.records.entity.ProblemListEntry;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Verification;
import com.tattvamedha.moms.records.mapper.ClinicalAlertMapper;
import com.tattvamedha.moms.records.mapper.PatientAllergyMapper;
import com.tattvamedha.moms.records.mapper.ProblemListEntryMapper;
import com.tattvamedha.moms.records.repository.ClinicalAlertRepository;
import com.tattvamedha.moms.records.repository.PatientAllergyRepository;
import com.tattvamedha.moms.records.repository.ProblemListEntryRepository;
import com.tattvamedha.moms.records.service.AllergySafetyService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AllergySafetyServiceImpl implements AllergySafetyService {

    static final String METHOD = "DIRECT_MATCH: recorded allergen compared with medicine name, generic name and medicine id. "
            + "Drug-class cross-reactivity is not inferred.";

    private final PatientAllergyRepository allergies;
    private final ClinicalAlertRepository alerts;
    private final ProblemListEntryRepository problems;
    private final PatientAllergyMapper allergyMapper;
    private final ClinicalAlertMapper alertMapper;
    private final ProblemListEntryMapper problemMapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional(readOnly = true)
    public AllergyCheckResult check(AllergyCheckRequest request) {
        UUID tenantId = scopes.tenantScope();
        List<PatientAllergy> relevant = allergies.findByTenantIdAndPatientIdAndStatus(tenantId, request.patientId(), RecordStatus.ACTIVE)
                .stream()
                .filter(a -> a.getVerification() != Verification.REFUTED)
                .filter(a -> a.getCategory() == AllergyCategory.MEDICATION || a.getCategory() == AllergyCategory.BIOLOGIC
                        || a.getCategory() == AllergyCategory.OTHER)
                .toList();
        List<AllergyConflict> conflicts = new ArrayList<>();
        for (AllergyCheckMedicine m : request.medicines()) {
            for (PatientAllergy a : relevant) {
                if (matches(a, m)) {
                    conflicts.add(new AllergyConflict(m.medicineId(), m.name(), a.getAllergen(), a.getSeverity().name(), a.getReaction()));
                }
            }
        }
        log.info("Allergy check performed medicines={} conflicts={}", request.medicines().size(), conflicts.size());
        return new AllergyCheckResult(true, conflicts, METHOD);
    }

    static boolean matches(PatientAllergy a, AllergyCheckMedicine m) {
        if (a.getMedicineId() != null && a.getMedicineId().equals(m.medicineId())) {
            return true;
        }
        String allergen = norm(a.getAllergen());
        if (allergen.length() < 3) {
            return false;
        }
        String name = norm(m.name());
        String generic = norm(m.genericName());
        return name.contains(allergen) || (!generic.isEmpty() && (generic.contains(allergen) || allergen.contains(generic)));
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    @Override
    @Transactional // writes a clinical-access audit record
    public PatientSafetySummary safetySummary(UUID patientId) {
        Scope scope = scopes.hospitalScope();
        UUID tenantId = scope.tenantId();
        var activeAllergies = allergies.findByTenantIdAndPatientIdAndStatus(tenantId, patientId, RecordStatus.ACTIVE).stream()
                .filter(a -> a.getVerification() != Verification.REFUTED).map(allergyMapper::toResponse).toList();
        LocalDate today = LocalDate.now();
        var activeAlerts = alerts.findAll(Specs.<ClinicalAlert>all(Specs.tenant(tenantId), Specs.eq("patientId", patientId),
                        Specs.eq("status", RecordStatus.ACTIVE))).stream()
                .filter(x -> x.getValidUntil() == null || !x.getValidUntil().isBefore(today))
                .map(alertMapper::toResponse).toList();
        var activeProblems = problems.findAll(Specs.<ProblemListEntry>all(Specs.tenant(tenantId), Specs.eq("patientId", patientId),
                Specs.eq("status", RecordStatus.ACTIVE))).stream().map(problemMapper::toResponse).toList();
        audit.record(tenantId, scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "SAFETY_SUMMARY_VIEWED",
                "Patient", patientId, patientId, null);
        return new PatientSafetySummary(patientId, activeAllergies, activeAlerts, activeProblems, activeAllergies.isEmpty());
    }
}
