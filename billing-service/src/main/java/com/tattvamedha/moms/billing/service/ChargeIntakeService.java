package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.BillingPolicy;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import com.tattvamedha.moms.billing.mapper.ChargeMapper;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeCancellation;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeConfirmation;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeEncounterLink;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Receives charges from clinical services (idempotent), handles reversals and confirmations, and posts the charges
 * billing itself raises (room periods, authorised manual charges). Every charge is attached to its visit's account and
 * keeps a price snapshot (tariff class, price source, price date, tax basis), so later catalogue changes never alter it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChargeIntakeService {

    /** Categories whose unit price already includes GST (retail MRP pricing). */
    static final Set<String> TAX_INCLUSIVE = Set.of("PHARMACY");
    /** Sources a payer's contracted tariff re-prices (catalogue services; never pharmacy MRP or room periods). */
    static final Set<String> PAYER_REPRICED = Set.of("APPOINTMENT", "CLINICAL_ORDER", "SURGERY", "MANUAL");
    /** Catalogue service types a cashier may charge by hand; diagnostics come only from orders, rooms only from occupancy. */
    static final Map<String, String> MANUAL_TYPES = Map.of("NURSING", "NURSING", "PROCEDURE", "PROCEDURE", "OTHER", "OTHER",
            "THERAPY", "THERAPY", "CONSULTATION", "CONSULTATION", "EMERGENCY", "EMERGENCY", "SURGERY", "SURGERY");

    private final ChargeRepository charges;
    private final ChargeMapper mapper;
    private final ScopeResolver scopes;
    private final LedgerWriter ledger;
    private final AccountService accounts;
    private final AccountEvents events;
    private final BillingPolicyService policies;
    private final TaxRuleService taxRules;
    private final ReferenceDataClient references;
    private final JdbcTemplate jdbc;
    private final AuditPublisher audit;

    /** What billing adds to a charge it creates itself (room periods, manual charges). */
    public record Extras(String tariffClass, String priceSource, LocalDate priceDate, Instant periodStart, Instant periodEnd,
                         String wardType, String manualReason, UUID accountId) {
        static final Extras NONE = new Extras(null, null, null, null, null, null, null, null);
    }

    @Transactional
    public ChargeResponse accept(ChargeRequest r, String headerKey) {
        Scope scope = scopes.hospitalScope();
        String key = r.idempotencyKey() != null ? r.idempotencyKey() : headerKey;
        return mapper.toResponse(post(scope, r, key, Extras.NONE));
    }

    /** Posts one charge (or returns the existing one for a repeated key). */
    @Transactional
    public Charge post(Scope scope, ChargeRequest r, String key, Extras x) {
        if (key == null || key.isBlank()) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Charges must carry an idempotency key.");
        }
        var existing = charges.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            log.debug("Duplicate charge delivery ignored key={}", key);
            return existing.get();
        }
        if (r.quantity() == null || r.quantity().signum() == 0 || r.unitPrice() == null || r.unitPrice().signum() < 0) {
            throw new BusinessRuleException("INVALID_CHARGE", "Charge quantity must be non-zero and unit price non-negative.");
        }
        Charge original = null;
        if (r.creditsIdempotencyKey() != null) {
            original = charges.findByIdempotencyKey(r.creditsIdempotencyKey()).orElse(null);
        }
        boolean credit = r.quantity().signum() < 0;
        if (credit && original == null && !(r.sourceType() != null && r.sourceType().endsWith("RETURN"))) {
            throw new BusinessRuleException("INVALID_CHARGE", "A negative quantity is accepted only for a return or a credit of an earlier charge.");
        }
        BillingAccount account;
        if (x.accountId() != null) {
            account = accounts.get(scope, x.accountId());
        } else if (original != null && original.getAccountId() != null) {
            account = accounts.get(scope, original.getAccountId()); // a return is credited to the visit that was charged
        } else {
            account = accounts.resolve(scope.tenantId(), scope.hospitalId(), r.patientId(), r.patientName(), r.patientUhid(),
                    r.encounterId(), r.admissionId(), r.sourceType(), r.sourceId(), r.chargedAt());
        }
        Charge c = new Charge();
        c.setTenantId(scope.tenantId());
        c.setHospitalId(scope.hospitalId());
        c.setIdempotencyKey(key);
        c.setAccountId(account.getId());
        c.setPatientId(r.patientId());
        c.setPatientName(r.patientName() == null ? account.getPatientName() : r.patientName());
        c.setPatientUhid(r.patientUhid() == null ? account.getPatientUhid() : r.patientUhid());
        c.setEncounterId(r.encounterId() != null ? r.encounterId() : original != null ? original.getEncounterId() : null);
        c.setAdmissionId(r.admissionId() != null ? r.admissionId() : account.getAdmissionId());
        c.setSourceService(r.sourceService());
        c.setSourceType(r.sourceType());
        c.setSourceId(r.sourceId());
        c.setServiceId(r.serviceId());
        c.setServiceCode(r.serviceCode());
        c.setDescription(r.description());
        c.setChargeCategory(r.chargeCategory());
        c.setQuantity(r.quantity());
        c.setUnitPrice(r.unitPrice());
        c.setTaxPercent(r.taxPercent() == null ? BigDecimal.ZERO : r.taxPercent());
        c.setHsnSacCode(r.hsnSacCode());
        c.setDiscountAllowed(r.discountAllowed());
        c.setDepartmentId(r.departmentId());
        c.setOrderedByStaffId(r.orderedByStaffId());
        c.setChargedAt(r.chargedAt() == null ? Instant.now() : r.chargedAt());
        c.setCreditsChargeId(original == null ? null : original.getId());
        c.setTariffClass(x.tariffClass());
        c.setPriceSource(x.priceSource() != null ? x.priceSource() : "SOURCE:" + (r.sourceService() == null ? "unknown" : r.sourceService()));
        c.setPriceDate(x.priceDate() != null ? x.priceDate() : c.getChargedAt().atZone(AccountService.ZONE).toLocalDate());
        c.setPeriodStart(x.periodStart());
        c.setPeriodEnd(x.periodEnd());
        c.setManualReason(x.manualReason());
        repriceForPayer(scope, account, c);
        applyTaxRule(scope, c, x.wardType());
        c.setStatus(holdUntilPerformed(scope, c) ? ChargeStatus.PENDING : ChargeStatus.UNBILLED);
        price(c);
        charges.save(c);
        if (c.getStatus() != ChargeStatus.PENDING) {
            ledger.debit(scope.tenantId(), scope.hospitalId(), c.getNetAmount().signum() >= 0 ? LedgerEntryType.CHARGE : LedgerEntryType.CHARGE_REVERSAL,
                    c.getPatientId(), null, "CHARGE", c.getId(), c.getNetAmount(), c.getDescription());
        }
        events.record(scope.tenantId(), scope.hospitalId(), account.getId(),
                c.getStatus() == ChargeStatus.PENDING ? "CHARGE_PENDING" : credit ? "CREDIT_POSTED" : "CHARGE_POSTED",
                c.getDescription() + " x " + c.getQuantity().stripTrailingZeros().toPlainString(), c.getNetAmount(), "Charge", c.getId());
        lateCharge(account, c);
        log.info("Charge accepted id={} source={}:{} net={} status={}", c.getId(), c.getSourceType(), c.getSourceId(), c.getNetAmount(), c.getStatus());
        return c;
    }

    /** A charge after settlement reopens the account and is flagged; it is never dropped or hidden. */
    private void lateCharge(BillingAccount account, Charge c) {
        if ("SETTLED".equals(account.getStatus())) {
            account.setStatus("OPEN");
            account.setLateChargePending(true);
            events.record(account.getTenantId(), account.getHospitalId(), account.getId(), "LATE_CHARGE_AFTER_SETTLEMENT",
                    c.getDescription() + " arrived after the account was settled; the account is open again", c.getNetAmount(), "Charge", c.getId());
        }
    }

    /** Applies the payer's contracted tariff when the catalogue has one for this service (price snapshot kept). */
    private void repriceForPayer(Scope scope, BillingAccount account, Charge c) {
        String cls = account.getPayerTariffClass();
        if (cls == null || c.getServiceId() == null || c.getTariffClass() != null || !PAYER_REPRICED.contains(c.getSourceType())
                || c.getQuantity().signum() < 0) {
            return;
        }
        try {
            var p = references.price(scope, c.getServiceId(), cls, c.getPriceDate());
            if (p != null && "TARIFF".equals(p.priceSource()) && p.unitPrice() != null) {
                c.setUnitPrice(p.unitPrice());
                c.setTaxPercent(p.taxPercent() == null ? c.getTaxPercent() : p.taxPercent());
                c.setTariffClass(cls);
                c.setPriceSource("PAYER_TARIFF:" + cls);
            }
        } catch (RuntimeException e) {
            log.warn("Payer tariff {} not applied to charge {}: {}", cls, c.getIdempotencyKey(), e.getMessage());
        }
    }

    private void applyTaxRule(Scope scope, Charge c, String wardType) {
        var applied = taxRules.apply(scope.tenantId(), scope.hospitalId(), c.getChargeCategory(), c.getUnitPrice(), c.getTariffClass(),
                wardType, c.getPriceDate());
        if (applied == null) {
            c.setTaxBasis(c.getTaxPercent().signum() == 0 ? "EXEMPT_OR_NIL" : "CATALOGUE_RATE");
            return;
        }
        c.setTaxPercent(applied.ratePercent());
        if (applied.hsnSacCode() != null) {
            c.setHsnSacCode(applied.hsnSacCode());
        }
        c.setTaxBasis(applied.basis());
    }

    /** Diagnostics billed on performance (hospital policy) wait for the department's confirmation. */
    private boolean holdUntilPerformed(Scope scope, Charge c) {
        if (!"CLINICAL_ORDER".equals(c.getSourceType()) || c.getQuantity().signum() < 0) {
            return false;
        }
        BillingPolicy p = policies.effective(scope.tenantId(), scope.hospitalId());
        boolean lab = "LAB".equals(c.getChargeCategory()) && "PERFORMED".equals(p.getLabChargePoint());
        boolean imaging = "RADIOLOGY".equals(c.getChargeCategory()) && "PERFORMED".equals(p.getRadiologyChargePoint());
        if (!lab && !imaging) {
            return false;
        }
        var performed = jdbc.query("SELECT performed_at FROM charge_confirmations WHERE tenant_id = ? AND hospital_id = ? AND source_type = ? AND source_id = ?",
                (rs, i) -> rs.getTimestamp(1).toInstant(), scope.tenantId(), scope.hospitalId(), c.getSourceType(), c.getSourceId());
        if (!performed.isEmpty()) {
            c.setConfirmedAt(performed.get(0));
            return false;
        }
        return true;
    }

    /** The department performed the service: pending charges become billable (idempotent; early confirmations are kept). */
    @Transactional
    public int confirm(ChargeConfirmation r) {
        if (r == null || r.sourceType() == null || r.sourceId() == null) {
            throw new BusinessRuleException("INVALID_CONFIRMATION", "Source is required.");
        }
        Scope scope = scopes.hospitalScope();
        Instant at = r.performedAt() == null ? Instant.now() : r.performedAt();
        jdbc.update("""
                INSERT INTO charge_confirmations (id, tenant_id, hospital_id, source_type, source_id, performed_at, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (tenant_id, hospital_id, source_type, source_id) DO NOTHING""",
                UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), r.sourceType(), r.sourceId(), Timestamp.from(at), Timestamp.from(Instant.now()));
        int n = 0;
        for (Charge c : charges.findByTenantIdAndHospitalIdAndSourceTypeAndSourceIdAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), r.sourceType(), r.sourceId())) {
            if (c.getStatus() != ChargeStatus.PENDING) {
                continue;
            }
            c.setStatus(ChargeStatus.UNBILLED);
            c.setConfirmedAt(at);
            ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.CHARGE, c.getPatientId(), null, "CHARGE", c.getId(),
                    c.getNetAmount(), c.getDescription());
            events.record(scope.tenantId(), scope.hospitalId(), c.getAccountId(), "CHARGE_CONFIRMED",
                    c.getDescription() + " performed", c.getNetAmount(), "Charge", c.getId());
            n++;
        }
        return n;
    }

    /**
     * Attaches a source's charges to an encounter (idempotent). Only charges with no encounter yet are changed, so a
     * charge can never be moved from one visit to another.
     */
    @Transactional
    public int linkEncounter(ChargeEncounterLink r) {
        if (r == null || r.sourceType() == null || r.sourceId() == null || r.encounterId() == null) {
            throw new BusinessRuleException("INVALID_CHARGE_LINK", "Source and encounter are required to link charges.");
        }
        Scope scope = scopes.hospitalScope();
        int linked = 0;
        for (Charge c : charges.findByTenantIdAndHospitalIdAndSourceTypeAndSourceIdAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), r.sourceType(), r.sourceId())) {
            if (c.getEncounterId() == null) {
                c.setEncounterId(r.encounterId());
                linked++;
            }
        }
        if ("APPOINTMENT".equals(r.sourceType())) {
            charges.flush();
            accounts.linkAppointmentToEncounter(scope.tenantId(), scope.hospitalId(), r.sourceId(), r.encounterId());
        }
        log.info("Charges linked to encounter source={}:{} encounter={} count={}", r.sourceType(), r.sourceId(), r.encounterId(), linked);
        return linked;
    }

    /**
     * Cancels the charge(s) of a clinical source. Pending and unbilled charges are voided; billed ones get a credit
     * reversal, which reaches the patient through a credit note on the original invoice.
     */
    @Transactional
    public void cancel(ChargeCancellation r) {
        Scope scope = scopes.hospitalScope();
        for (Charge c : charges.findByTenantIdAndHospitalIdAndSourceTypeAndSourceIdAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), r.sourceType(), r.sourceId())) {
            cancelOne(scope, c, r.reason());
        }
        log.info("Charge cancellation processed source={}:{}", r.sourceType(), r.sourceId());
    }

    /** Voids (pending / unbilled) or reverses (billed) one charge. Returns the reversal, if one was created. */
    Charge cancelOne(Scope scope, Charge c, String reason) {
        if (c.getStatus() == ChargeStatus.CANCELLED) {
            return null;
        }
        if (c.getStatus() == ChargeStatus.PENDING) {
            c.setStatus(ChargeStatus.CANCELLED);
            c.setCancellationReason(reason);
            events.record(scope.tenantId(), scope.hospitalId(), c.getAccountId(), "CHARGE_CANCELLED",
                    "Pending: " + c.getDescription() + " (" + reason + ")", c.getNetAmount(), "Charge", c.getId());
            return null;
        }
        if (c.getStatus() == ChargeStatus.UNBILLED) {
            c.setStatus(ChargeStatus.CANCELLED);
            c.setCancellationReason(reason);
            ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.CHARGE_REVERSAL, c.getPatientId(), null,
                    "CHARGE", c.getId(), c.getNetAmount().abs(), "Cancelled: " + c.getDescription());
            events.record(scope.tenantId(), scope.hospitalId(), c.getAccountId(), "CHARGE_CANCELLED",
                    c.getDescription() + " (" + reason + ")", c.getNetAmount(), "Charge", c.getId());
            return null;
        }
        String key = "reversal:" + c.getId();
        var done = charges.findByIdempotencyKey(key);
        if (done.isPresent()) {
            return done.get();
        }
        Charge rev = new Charge();
        rev.setTenantId(c.getTenantId());
        rev.setHospitalId(c.getHospitalId());
        rev.setIdempotencyKey(key);
        rev.setAccountId(c.getAccountId());
        rev.setPatientId(c.getPatientId());
        rev.setPatientName(c.getPatientName());
        rev.setPatientUhid(c.getPatientUhid());
        rev.setEncounterId(c.getEncounterId());
        rev.setAdmissionId(c.getAdmissionId());
        rev.setSourceService(c.getSourceService());
        rev.setSourceType(c.getSourceType());
        rev.setSourceId(c.getSourceId());
        rev.setServiceId(c.getServiceId());
        rev.setServiceCode(c.getServiceCode());
        rev.setDescription(truncate("Reversal: " + c.getDescription(), 300));
        rev.setChargeCategory(c.getChargeCategory());
        rev.setQuantity(c.getQuantity().negate());
        rev.setUnitPrice(c.getUnitPrice());
        rev.setTaxPercent(c.getTaxPercent());
        rev.setHsnSacCode(c.getHsnSacCode());
        rev.setTaxBasis(c.getTaxBasis());
        rev.setTariffClass(c.getTariffClass());
        rev.setPriceSource(c.getPriceSource());
        rev.setPriceDate(c.getPriceDate());
        rev.setPeriodStart(c.getPeriodStart());
        rev.setPeriodEnd(c.getPeriodEnd());
        rev.setDiscountAllowed(false);
        rev.setChargedAt(Instant.now());
        rev.setStatus(ChargeStatus.UNBILLED);
        rev.setReversalOfId(c.getId());
        rev.setCreditsChargeId(c.getId());
        rev.setCancellationReason(reason);
        price(rev);
        charges.save(rev);
        ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.CHARGE_REVERSAL, c.getPatientId(), null,
                "CHARGE", rev.getId(), rev.getNetAmount().abs(), rev.getDescription());
        events.record(scope.tenantId(), scope.hospitalId(), c.getAccountId(), "CHARGE_REVERSED",
                c.getDescription() + " (" + reason + "); credit awaits a credit note", rev.getNetAmount(), "Charge", rev.getId());
        return rev;
    }

    // ------------------------------------------------------------------ authorised manual charges and reversals

    public record ManualChargeRequest(
            @NotNull(message = "Choose the service from the catalogue") UUID serviceId,
            @NotNull @DecimalMin(value = "0.001", message = "Quantity must be greater than zero")
            @DecimalMax(value = "1000", message = "Quantity is too large") @Digits(integer = 9, fraction = 3) BigDecimal quantity,
            @NotBlank(message = "Say what was provided and why it is billable") @Size(max = 500) String reason,
            Instant performedAt) {
    }

    /**
     * A billable nursing service, consumable or procedure entered by billing staff. The price always comes from the
     * catalogue (payer tariff when the account has one), never typed in; diagnostics and room charges cannot be entered.
     */
    @Transactional
    public ChargeResponse manual(UUID accountId, ManualChargeRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Manual charges must include an Idempotency-Key header.");
        }
        BillingAccount a = accounts.lock(scope, accountId);
        if ("MERGED".equals(a.getStatus()) || "CANCELLED".equals(a.getStatus())) {
            throw new BusinessRuleException("ACCOUNT_NOT_OPEN", "This account is closed.");
        }
        String key = "manual:" + scope.tenantId() + ":" + idempotencyKey;
        var replay = charges.findByIdempotencyKey(key);
        if (replay.isPresent()) {
            return mapper.toResponse(replay.get());
        }
        Instant at = r.performedAt() == null ? Instant.now() : r.performedAt();
        if (at.isAfter(Instant.now().plusSeconds(300))) {
            throw new BusinessRuleException("PERFORMED_IN_FUTURE", "A charge cannot be dated in the future.");
        }
        LocalDate day = at.atZone(AccountService.ZONE).toLocalDate();
        String cls = a.getPayerTariffClass() == null ? "GENERAL" : a.getPayerTariffClass();
        var p = references.price(scope, r.serviceId(), cls, day);
        String category = MANUAL_TYPES.get(String.valueOf(p.serviceType()));
        if (category == null) {
            throw new BusinessRuleException("SERVICE_NOT_MANUALLY_BILLABLE",
                    "'" + p.serviceName() + "' is billed automatically (orders, pharmacy or room occupancy) and cannot be entered by hand.");
        }
        if (p.unitPrice() == null) {
            throw new BusinessRuleException("PRICE_NOT_CONFIGURED", "'" + p.serviceName() + "' has no price in the catalogue.");
        }
        UUID source = UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ChargeRequest req = new ChargeRequest(key, scope.tenantId(), scope.hospitalId(), a.getPatientId(), a.getPatientName(),
                a.getPatientUhid(), a.getEncounterId(), a.getAdmissionId(), "billing-service", "MANUAL", source, p.serviceId(),
                p.serviceCode(), p.serviceName(), category, r.quantity(), p.unitPrice(), p.taxPercent(), p.hsnSacCode(),
                p.discountAllowed(), p.departmentId(), scope.actor().staffId(), at);
        Charge c = post(scope, req, key, new Extras(cls,
                "CATALOGUE:" + p.priceSource(), day, null, null, null, r.reason().trim(), a.getId()));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "MANUAL_CHARGE_POSTED", "Charge", c.getId(),
                a.getPatientId(), p.serviceName() + " x " + r.quantity() + ": " + r.reason());
        return mapper.toResponse(c);
    }

    public record ReverseRequest(@NotBlank(message = "Say why the charge is being reversed") @Size(max = 500) String reason) {
    }

    /** Authorised correction of one charge: voided if not yet invoiced, otherwise reversed for a credit note. */
    @Transactional
    public ChargeResponse reverse(UUID chargeId, ReverseRequest r) {
        Scope scope = scopes.hospitalScope();
        Charge c = charges.findByIdAndTenantIdAndHospitalId(chargeId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("CHARGE_NOT_FOUND", "Charge not found."));
        if (c.getReversalOfId() != null || c.getQuantity().signum() < 0) {
            throw new BusinessRuleException("CHARGE_IS_A_CREDIT", "A credit cannot be reversed.");
        }
        if (c.getStatus() == ChargeStatus.CANCELLED) {
            throw new InvalidStateTransitionException("CHARGE_ALREADY_CANCELLED", "This charge is already cancelled.");
        }
        if (c.getStatus() == ChargeStatus.BILLED && jdbc.queryForObject("""
                SELECT count(*) FROM invoice_lines l JOIN invoices i ON i.id = l.invoice_id
                WHERE l.charge_id = ? AND l.active AND i.status = 'DRAFT'""", Integer.class, c.getId()) > 0) {
            throw new BusinessRuleException("CHARGE_ON_DRAFT_INVOICE", "Remove the charge by cancelling the draft invoice first.");
        }
        String reason = r.reason().trim() + " (by " + ActorResolver.currentDisplayName() + ")";
        Charge rev = cancelOne(scope, c, reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "CHARGE_REVERSED", "Charge", c.getId(),
                c.getPatientId(), c.getDescription() + ": " + r.reason());
        return mapper.toResponse(rev != null ? rev : c);
    }

    @Transactional(readOnly = true)
    public PageResponse<ChargeResponse> list(UUID patientId, UUID encounterId, UUID admissionId, ChargeStatus status, int page, int size) {
        return list(patientId, encounterId, admissionId, null, status, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<ChargeResponse> list(UUID patientId, UUID encounterId, UUID admissionId, UUID accountId, ChargeStatus status,
                                             int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Charge>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("encounterId", encounterId), Specs.eq("admissionId", admissionId), Specs.eq("accountId", accountId),
                Specs.eq("status", status));
        return PageResponse.of(charges.findAll(spec, PageRequests.of(page, size, "chargedAt,asc", Set.of("chargedAt"), "chargedAt,asc")),
                mapper::toResponse);
    }

    List<Charge> forAccount(UUID accountId) {
        return charges.findByAccountIdOrderByChargedAtAscCreatedAtAsc(accountId);
    }

    static void price(Charge c) {
        BigDecimal gross = c.getQuantity().multiply(c.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = c.getTaxPercent();
        BigDecimal tax;
        BigDecimal net;
        if (TAX_INCLUSIVE.contains(c.getChargeCategory())) {
            tax = gross.multiply(rate).divide(BigDecimal.valueOf(100).add(rate), 2, RoundingMode.HALF_UP);
            net = gross;
            gross = gross.subtract(tax);
        } else {
            tax = gross.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            net = gross.add(tax);
        }
        c.setGrossAmount(gross);
        c.setTaxAmount(tax);
        c.setNetAmount(net);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
