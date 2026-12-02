package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.repository.BillingAccountRepository;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher.AdmissionAccount;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 24: billing accounts. One account per visit, keyed by {@link #visitKey}: an admission, else an encounter,
 * else the appointment (consultation charged before the encounter exists), else a walk-in day (counter pharmacy).
 * Charges of different visits never share an account, so an invoice can never mix visits.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    static final Set<String> PAYER_TYPES = Set.of("SELF", "INSURANCE", "TPA", "CORPORATE", "GOVERNMENT_SCHEME", "OTHER");

    private final BillingAccountRepository accounts;
    private final ChargeRepository charges;
    private final InvoiceRepository invoices;
    private final DocumentNumberService numbers;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;
    private final AccountEvents events;
    private final AuditPublisher audit;

    /** Same rule as the V7 backfill. */
    static String visitKey(UUID admissionId, UUID encounterId, String sourceType, UUID sourceId, UUID patientId, Instant at) {
        if (admissionId != null) {
            return "ADMISSION:" + admissionId;
        }
        if (encounterId != null) {
            return "ENCOUNTER:" + encounterId;
        }
        if ("APPOINTMENT".equals(sourceType) && sourceId != null) {
            return "APPOINTMENT:" + sourceId;
        }
        return "WALKIN:" + patientId + ":" + (at == null ? Instant.now() : at).atZone(ZONE).toLocalDate();
    }

    /** The account a charge belongs to (created on first use). A different patient on the same visit is refused. */
    @Transactional
    public BillingAccount resolve(UUID tenantId, UUID hospitalId, UUID patientId, String patientName, String uhid, UUID encounterId,
                                  UUID admissionId, String sourceType, UUID sourceId, Instant at) {
        BillingAccount a;
        if (admissionId == null && encounterId != null) {
            List<BillingAccount> existing = accounts.forEncounter(tenantId, hospitalId, encounterId);
            a = existing.isEmpty()
                    ? findOrCreate(tenantId, hospitalId, "ENCOUNTER:" + encounterId, "OPD", patientId, patientName, uhid, encounterId, null, null, at)
                    : existing.get(0);
        } else {
            String key = visitKey(admissionId, encounterId, sourceType, sourceId, patientId, at);
            String type = admissionId != null ? "IPD" : key.startsWith("WALKIN:") ? "WALK_IN" : "OPD";
            a = findOrCreate(tenantId, hospitalId, key, type, patientId, patientName, uhid, encounterId, admissionId,
                    "APPOINTMENT".equals(sourceType) ? sourceId : null, at);
        }
        a = followMerge(a);
        if (!a.getPatientId().equals(patientId)) {
            throw new BusinessRuleException("ACCOUNT_PATIENT_MISMATCH",
                    "This visit belongs to a different patient; the charge was not posted.");
        }
        return a;
    }

    BillingAccount followMerge(BillingAccount a) {
        int guard = 0;
        while ("MERGED".equals(a.getStatus()) && a.getMergedIntoId() != null && guard++ < 5) {
            a = accounts.findById(a.getMergedIntoId()).orElse(a);
        }
        return a;
    }

    private BillingAccount findOrCreate(UUID t, UUID h, String key, String type, UUID patientId, String patientName, String uhid,
                                        UUID encounterId, UUID admissionId, UUID appointmentId, Instant at) {
        var found = accounts.findByTenantIdAndHospitalIdAndVisitKey(t, h, key);
        if (found.isPresent()) {
            return found.get();
        }
        Instant now = Instant.now();
        // ON CONFLICT: two charges of a new visit arriving together create one account, never two.
        int inserted = jdbc.update("""
                INSERT INTO billing_accounts (id, tenant_id, hospital_id, account_number, account_type, visit_key, patient_id,
                       patient_name, patient_uhid, encounter_id, admission_id, appointment_id, status, opened_at, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, 0)
                ON CONFLICT (tenant_id, hospital_id, visit_key) DO NOTHING""",
                UUID.randomUUID(), t, h, numbers.next(t, h, "ACC"), type, key, patientId,
                patientName == null || patientName.isBlank() ? "Patient" : patientName, uhid, encounterId, admissionId, appointmentId,
                Timestamp.from(at == null ? now : at), Timestamp.from(now), Timestamp.from(now));
        BillingAccount a = accounts.findByTenantIdAndHospitalIdAndVisitKey(t, h, key).orElseThrow();
        if (inserted == 1) {
            events.record(t, h, a.getId(), "ACCOUNT_OPENED", type + " account " + a.getAccountNumber(), null, null, null);
            log.info("Billing account opened id={} type={} key={}", a.getId(), type, key);
        }
        return a;
    }

    /** IPD account at admission (admission-service, through the outbox). Idempotent. */
    @Transactional
    public BillingAccount openAdmission(AdmissionAccount r) {
        if (r == null || r.admissionId() == null || r.patientId() == null) {
            throw new BusinessRuleException("INVALID_ACCOUNT", "Admission and patient are required.");
        }
        Scope scope = scopes.hospitalScope();
        return resolve(scope.tenantId(), scope.hospitalId(), r.patientId(), r.patientName(), r.patientUhid(), null, r.admissionId(),
                "ADMISSION", r.admissionId(), r.admittedAt());
    }

    /**
     * The encounter opened for an appointment whose consultation was already charged: the appointment's account
     * becomes the encounter's account. If charges for the encounter already started another account, the two are
     * merged into whichever has no invoice yet (a charge on an issued invoice is never moved).
     */
    @Transactional
    public void linkAppointmentToEncounter(UUID tenantId, UUID hospitalId, UUID appointmentId, UUID encounterId) {
        var appt = accounts.findByTenantIdAndHospitalIdAndVisitKey(tenantId, hospitalId, "APPOINTMENT:" + appointmentId);
        if (appt.isEmpty() || "MERGED".equals(appt.get().getStatus())) {
            return;
        }
        BillingAccount a = appt.get();
        if (a.getEncounterId() != null && !a.getEncounterId().equals(encounterId)) {
            return; // an account is never moved to another visit
        }
        List<BillingAccount> others = accounts.forEncounter(tenantId, hospitalId, encounterId).stream()
                .filter(x -> !x.getId().equals(a.getId())).toList();
        if (others.isEmpty()) {
            if (a.getEncounterId() == null) {
                a.setEncounterId(encounterId);
                events.record(tenantId, hospitalId, a.getId(), "ENCOUNTER_LINKED", "Consultation linked to the OPD encounter", null, "Encounter", encounterId);
            }
            return;
        }
        BillingAccount other = others.get(0);
        if (!other.getPatientId().equals(a.getPatientId())) {
            log.warn("Encounter {} and appointment {} belong to different patients; accounts not merged", encounterId, appointmentId);
            return;
        }
        if (!hasActiveInvoices(a)) {
            merge(a, other);
        } else if (!hasActiveInvoices(other)) {
            a.setEncounterId(encounterId);
            merge(other, a);
        } else {
            log.warn("Appointment {} and encounter {} both have invoices; accounts kept separate", appointmentId, encounterId);
        }
    }

    private boolean hasActiveInvoices(BillingAccount a) {
        return invoices.findByAccountIdOrderByCreatedAtAsc(a.getId()).stream().anyMatch(i -> i.getStatus() != InvoiceStatus.CANCELLED);
    }

    private void merge(BillingAccount from, BillingAccount into) {
        for (Charge c : charges.findByAccountIdOrderByChargedAtAscCreatedAtAsc(from.getId())) {
            c.setAccountId(into.getId());
        }
        jdbc.update("UPDATE deposits SET account_id = ? WHERE account_id = ?", into.getId(), from.getId());
        from.setStatus("MERGED");
        from.setMergedIntoId(into.getId());
        events.record(from.getTenantId(), from.getHospitalId(), from.getId(), "ACCOUNT_MERGED", "Merged into " + into.getAccountNumber(), null, "BillingAccount", into.getId());
        events.record(into.getTenantId(), into.getHospitalId(), into.getId(), "ACCOUNT_MERGED_IN", "Charges of " + from.getAccountNumber() + " moved here", null, "BillingAccount", from.getId());
    }

    // ------------------------------------------------------------------ reads

    public BillingAccount get(Scope scope, UUID id) {
        return accounts.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .map(this::followMerge)
                .orElseThrow(() -> new ResourceNotFoundException("BILLING_ACCOUNT_NOT_FOUND", "Billing account not found."));
    }

    public BillingAccount lock(Scope scope, UUID id) {
        return accounts.lockById(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("BILLING_ACCOUNT_NOT_FOUND", "Billing account not found."));
    }

    public record AccountRow(UUID id, String accountNumber, String accountType, String status, UUID patientId, String patientName,
                             String patientUhid, UUID encounterId, UUID admissionId, String payerType, String payerName,
                             Instant openedAt, Instant settledAt, boolean lateChargePending, BigDecimal charges, BigDecimal unbilled,
                             BigDecimal pending, BigDecimal patientDue, BigDecimal depositBalance, BigDecimal payerReceivable) {
    }

    /**
     * Accounts of the hospital with live totals. {@code outstanding} keeps only accounts where the patient still owes
     * money or charges are not yet invoiced.
     */
    @Transactional(readOnly = true)
    public PageResponse<AccountRow> list(String type, String status, UUID patientId, String q, boolean outstanding, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<BillingAccount>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("accountType", type),
                Specs.eq("status", status), Specs.eq("patientId", patientId), Specs.search(q, "accountNumber", "patientName", "patientUhid"),
                (root, query, cb) -> cb.notEqual(root.get("status"), "MERGED"));
        if (outstanding) {
            spec = spec.and((root, query, cb) -> {
                var unbilled = query.subquery(Integer.class);
                var c = unbilled.from(Charge.class);
                unbilled.select(cb.literal(1)).where(cb.equal(c.get("accountId"), root.get("id")),
                        cb.equal(c.get("status"), com.tattvamedha.moms.billing.entity.enums.ChargeStatus.UNBILLED));
                var owing = query.subquery(Integer.class);
                var i = owing.from(Invoice.class);
                owing.select(cb.literal(1)).where(cb.equal(i.get("accountId"), root.get("id")),
                        cb.greaterThan(i.get("balanceDue"), BigDecimal.ZERO), i.get("status").in(InvoiceStatus.ISSUED, InvoiceStatus.PARTIALLY_PAID));
                return cb.or(cb.exists(unbilled), cb.exists(owing), cb.isTrue(root.get("lateChargePending")));
            });
        }
        var result = accounts.findAll(spec, PageRequests.of(page, size, "openedAt,desc", Set.of("openedAt", "accountNumber"), "openedAt,desc"));
        return PageResponse.of(result, this::row);
    }

    public AccountRow row(BillingAccount a) {
        var t = jdbc.queryForMap("""
                SELECT
                  coalesce((SELECT sum(net_amount) FROM charges WHERE account_id = ? AND status IN ('UNBILLED','BILLED')), 0) AS charges,
                  coalesce((SELECT sum(net_amount) FROM charges WHERE account_id = ? AND status = 'UNBILLED'), 0) AS unbilled,
                  coalesce((SELECT sum(net_amount) FROM charges WHERE account_id = ? AND status = 'PENDING'), 0) AS pending,
                  coalesce((SELECT sum(balance_due) FROM invoices WHERE account_id = ? AND status IN ('ISSUED','PARTIALLY_PAID')), 0) AS due,
                  coalesce((SELECT sum(balance) FROM deposits WHERE account_id = ? AND status = 'ACTIVE'), 0) AS deposits,
                  coalesce((SELECT sum(payer_amount - payer_settled_amount) FROM invoices WHERE account_id = ? AND status <> 'CANCELLED'), 0) AS payer
                """, a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId());
        BigDecimal unbilled = (BigDecimal) t.get("unbilled");
        return new AccountRow(a.getId(), a.getAccountNumber(), a.getAccountType(), a.getStatus(), a.getPatientId(), a.getPatientName(),
                a.getPatientUhid(), a.getEncounterId(), a.getAdmissionId(), a.getPayerType(), a.getPayerName(), a.getOpenedAt(),
                a.getSettledAt(), a.isLateChargePending(), (BigDecimal) t.get("charges"), unbilled, (BigDecimal) t.get("pending"),
                ((BigDecimal) t.get("due")).add(unbilled.max(BigDecimal.ZERO)), (BigDecimal) t.get("deposits"), (BigDecimal) t.get("payer"));
    }

    /** Account of an admission or encounter (for the admission / encounter screens). */
    @Transactional(readOnly = true)
    public BillingAccount forVisit(UUID admissionId, UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        if (admissionId != null) {
            return accounts.forAdmission(scope.tenantId(), scope.hospitalId(), admissionId)
                    .orElseThrow(() -> new ResourceNotFoundException("BILLING_ACCOUNT_NOT_FOUND", "No billing account for this admission yet."));
        }
        if (encounterId != null) {
            return accounts.forEncounter(scope.tenantId(), scope.hospitalId(), encounterId).stream().findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("BILLING_ACCOUNT_NOT_FOUND", "No charges for this visit yet."));
        }
        throw new BusinessRuleException("VISIT_REQUIRED", "Give an admission or an encounter.");
    }

    // ------------------------------------------------------------------ payer

    public record PayerRequest(
            @Pattern(regexp = "SELF|INSURANCE|TPA|CORPORATE|GOVERNMENT_SCHEME|OTHER", message = "Choose who pays") String payerType,
            @Size(max = 200) String payerName,
            @Size(max = 100) String policyNumber,
            @Size(max = 100) String memberId,
            @Size(max = 100) String preauthNumber,
            @Pattern(regexp = "GENERAL|SEMI_PRIVATE|PRIVATE|ICU|INSURANCE|CORPORATE|GOVERNMENT_SCHEME|STAFF") String tariffClass,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal coverageLimit,
            @DecimalMin("0") @DecimalMax("100") BigDecimal copayPercent,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal deductible,
            @Size(max = 300) String excludedCategories,
            @Size(max = 1000) String notes,
            @NotBlank(message = "Say why the payer details are being set or changed") @Size(max = 500) String reason) {
    }

    /**
     * Who pays for this visit. Changing the payer affects invoices issued from now on; issued invoices keep their split.
     * A digital health ID (ABHA) is never evidence of scheme cover: scheme payers are entered here by billing staff.
     */
    @Transactional
    public BillingAccount updatePayer(UUID accountId, PayerRequest r) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = lock(scope, accountId);
        if (!"OPEN".equals(a.getStatus())) {
            throw new BusinessRuleException("ACCOUNT_NOT_OPEN", "Payer details can be changed only while the account is open.");
        }
        String type = r.payerType() == null ? "SELF" : r.payerType();
        if (!"SELF".equals(type) && (r.payerName() == null || r.payerName().isBlank())) {
            throw new BusinessRuleException("PAYER_NAME_REQUIRED", "Enter the insurer, TPA, company or scheme name.");
        }
        String before = a.getPayerType() + (a.getPayerName() == null ? "" : " " + a.getPayerName());
        a.setPayerType(type);
        boolean self = "SELF".equals(type);
        a.setPayerName(self ? null : r.payerName().trim());
        a.setPayerPolicyNumber(self ? null : r.policyNumber());
        a.setPayerMemberId(self ? null : r.memberId());
        a.setPayerPreauthNumber(self ? null : r.preauthNumber());
        a.setPayerTariffClass(self ? null : r.tariffClass());
        a.setPayerCoverageLimit(self ? null : r.coverageLimit());
        a.setPayerCopayPercent(self ? null : r.copayPercent());
        a.setPayerDeductible(self ? null : r.deductible());
        a.setPayerExcludedCategories(self ? null : r.excludedCategories());
        a.setPayerNotes(r.notes());
        a.setPayerUpdatedAt(Instant.now());
        a.setPayerUpdatedBy(scope.actor().userId());
        events.record(scope.tenantId(), scope.hospitalId(), a.getId(), "PAYER_CHANGED",
                before + " -> " + type + (self ? "" : " " + a.getPayerName()) + ": " + r.reason().trim(), null, null, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "BILLING_PAYER_CHANGED", "BillingAccount",
                a.getId(), a.getPatientId(), type);
        return a;
    }

    static boolean same(Object a, Object b) {
        return Objects.equals(a, b);
    }
}
