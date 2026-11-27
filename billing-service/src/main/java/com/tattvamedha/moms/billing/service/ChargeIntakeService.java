package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import com.tattvamedha.moms.billing.mapper.ChargeMapper;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeCancellation;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeEncounterLink;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Receives charges from clinical services (idempotent) and handles reversals. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChargeIntakeService {

    /** Categories whose unit price already includes GST (retail MRP pricing). */
    static final Set<String> TAX_INCLUSIVE = Set.of("PHARMACY");

    private final ChargeRepository charges;
    private final ChargeMapper mapper;
    private final ScopeResolver scopes;
    private final LedgerWriter ledger;

    @Transactional
    public ChargeResponse accept(ChargeRequest r, String headerKey) {
        Scope scope = scopes.hospitalScope();
        String key = r.idempotencyKey() != null ? r.idempotencyKey() : headerKey;
        if (key == null) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Charges must carry an idempotency key.");
        }
        var existing = charges.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            log.debug("Duplicate charge delivery ignored key={}", key);
            return mapper.toResponse(existing.get());
        }
        if (r.quantity() == null || r.quantity().signum() == 0 || r.unitPrice() == null || r.unitPrice().signum() < 0) {
            throw new BusinessRuleException("INVALID_CHARGE", "Charge quantity must be non-zero and unit price non-negative.");
        }
        Charge c = new Charge();
        c.setTenantId(scope.tenantId());
        c.setHospitalId(scope.hospitalId());
        c.setIdempotencyKey(key);
        c.setPatientId(r.patientId());
        c.setPatientName(r.patientName());
        c.setPatientUhid(r.patientUhid());
        c.setEncounterId(r.encounterId());
        c.setAdmissionId(r.admissionId());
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
        c.setStatus(ChargeStatus.UNBILLED);
        price(c);
        charges.save(c);
        ledger.debit(scope.tenantId(), scope.hospitalId(), c.getNetAmount().signum() >= 0 ? LedgerEntryType.CHARGE : LedgerEntryType.CHARGE_REVERSAL,
                c.getPatientId(), null, "CHARGE", c.getId(), c.getNetAmount(), c.getDescription());
        log.info("Charge accepted id={} source={}:{} net={}", c.getId(), c.getSourceType(), c.getSourceId(), c.getNetAmount());
        return mapper.toResponse(c);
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
        log.info("Charges linked to encounter source={}:{} encounter={} count={}", r.sourceType(), r.sourceId(), r.encounterId(), linked);
        return linked;
    }

    /** Cancels the charge(s) of a clinical source. Unbilled charges are voided; billed ones get a credit reversal. */
    @Transactional
    public void cancel(ChargeCancellation r) {
        Scope scope = scopes.hospitalScope();
        for (Charge c : charges.findByTenantIdAndHospitalIdAndSourceTypeAndSourceIdAndReversalOfIdIsNull(
                scope.tenantId(), scope.hospitalId(), r.sourceType(), r.sourceId())) {
            if (c.getStatus() == ChargeStatus.CANCELLED) {
                continue;
            }
            if (c.getStatus() == ChargeStatus.UNBILLED) {
                c.setStatus(ChargeStatus.CANCELLED);
                c.setCancellationReason(r.reason());
                ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.CHARGE_REVERSAL, c.getPatientId(), null,
                        "CHARGE", c.getId(), c.getNetAmount().abs(), "Cancelled: " + c.getDescription());
            } else {
                String key = "reversal:" + c.getId();
                if (charges.findByIdempotencyKey(key).isPresent()) {
                    continue;
                }
                Charge rev = new Charge();
                rev.setTenantId(c.getTenantId());
                rev.setHospitalId(c.getHospitalId());
                rev.setIdempotencyKey(key);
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
                rev.setDescription("Reversal: " + c.getDescription());
                rev.setChargeCategory(c.getChargeCategory());
                rev.setQuantity(c.getQuantity().negate());
                rev.setUnitPrice(c.getUnitPrice());
                rev.setTaxPercent(c.getTaxPercent());
                rev.setHsnSacCode(c.getHsnSacCode());
                rev.setDiscountAllowed(false);
                rev.setChargedAt(Instant.now());
                rev.setStatus(ChargeStatus.UNBILLED);
                rev.setReversalOfId(c.getId());
                rev.setCancellationReason(r.reason());
                price(rev);
                charges.save(rev);
                ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.CHARGE_REVERSAL, c.getPatientId(), null,
                        "CHARGE", rev.getId(), rev.getNetAmount().abs(), rev.getDescription());
            }
        }
        log.info("Charge cancellation processed source={}:{}", r.sourceType(), r.sourceId());
    }

    @Transactional(readOnly = true)
    public PageResponse<ChargeResponse> list(UUID patientId, UUID encounterId, UUID admissionId, ChargeStatus status, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Charge>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("encounterId", encounterId), Specs.eq("admissionId", admissionId), Specs.eq("status", status));
        return PageResponse.of(charges.findAll(spec, PageRequests.of(page, size, "chargedAt,asc", Set.of("chargedAt"), "chargedAt,asc")),
                mapper::toResponse);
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
}
