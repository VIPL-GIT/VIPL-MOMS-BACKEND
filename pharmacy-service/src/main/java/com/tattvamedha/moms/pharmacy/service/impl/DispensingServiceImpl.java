package com.tattvamedha.moms.pharmacy.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ResourceUnavailableException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.outbox.IdempotencyGuard;
import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispensationDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispenseLineRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispenseRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingCancellation;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingItem;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingPrescription;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.PrescriptionDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReturnLineRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReturnRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;
import com.tattvamedha.moms.pharmacy.entity.Dispensation;
import com.tattvamedha.moms.pharmacy.entity.DispensationLine;
import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescriptionItem;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.DispensationStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.mapper.DispensationLineMapper;
import com.tattvamedha.moms.pharmacy.mapper.DispensationMapper;
import com.tattvamedha.moms.pharmacy.mapper.PharmacyPrescriptionItemMapper;
import com.tattvamedha.moms.pharmacy.mapper.PharmacyPrescriptionMapper;
import com.tattvamedha.moms.pharmacy.repository.DispensationLineRepository;
import com.tattvamedha.moms.pharmacy.repository.DispensationRepository;
import com.tattvamedha.moms.pharmacy.repository.MedicineBatchRepository;
import com.tattvamedha.moms.pharmacy.repository.PharmacyPrescriptionItemRepository;
import com.tattvamedha.moms.pharmacy.repository.PharmacyPrescriptionRepository;
import com.tattvamedha.moms.pharmacy.repository.PharmacyStoreRepository;
import com.tattvamedha.moms.pharmacy.service.DispensingService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class DispensingServiceImpl implements DispensingService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.pharmacy.service.PharmacyAlertService stockAlerts;
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private final PharmacyPrescriptionRepository prescriptions;
    private final PharmacyPrescriptionItemRepository items;
    private final DispensationRepository dispensations;
    private final DispensationLineRepository lines;
    private final MedicineBatchRepository batches;
    private final PharmacyStoreRepository stores;
    private final PharmacyPrescriptionMapper rxMapper;
    private final PharmacyPrescriptionItemMapper itemMapper;
    private final DispensationMapper dispensationMapper;
    private final DispensationLineMapper lineMapper;
    private final StockServiceImpl stock;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final OutboxService outbox;
    private final ChargePublisher charges;
    private final IdempotencyGuard idempotency;

    // ------------------------------------------------------------------ intake

    @Override
    @Transactional
    public void receivePrescription(IncomingPrescription in, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "pharmacy.prescription-received")
                || prescriptions.findByTenantIdAndHospitalIdAndPrescriptionId(scope.tenantId(), scope.hospitalId(), in.prescriptionId()).isPresent()) {
            return;
        }
        PharmacyPrescription p = new PharmacyPrescription();
        p.setTenantId(scope.tenantId());
        p.setHospitalId(scope.hospitalId());
        p.setPrescriptionId(in.prescriptionId());
        p.setPrescriptionNumber(in.prescriptionNumber());
        p.setEncounterId(in.encounterId());
        p.setAdmissionId(in.admissionId());
        p.setPatientId(in.patientId());
        p.setPatientName(in.patientName());
        p.setPatientUhid(in.patientUhid());
        p.setPrescriberId(in.prescriberId());
        p.setPrescriberName(in.prescriberName());
        p.setIssuedAt(in.issuedAt());
        p.setStatus(RxStatus.PENDING);
        prescriptions.save(p);
        for (IncomingItem i : in.items()) {
            PharmacyPrescriptionItem item = new PharmacyPrescriptionItem();
            item.setTenantId(scope.tenantId());
            item.setHospitalId(scope.hospitalId());
            item.setPrescription(p);
            item.setPrescriptionItemId(i.prescriptionItemId());
            item.setMedicineId(i.medicineId());
            item.setMedicineName(i.medicineName());
            item.setDose(i.dose());
            item.setRoute(i.route());
            item.setFrequency(i.frequency());
            item.setDurationDays(i.durationDays());
            item.setInstructions(i.instructions());
            item.setQuantityPrescribed(i.quantity());
            item.setQuantityDispensed(0);
            item.setQuantityReturned(0);
            items.save(item);
        }
        log.info("Prescription received in pharmacy id={} number={} items={}", p.getId(), p.getPrescriptionNumber(), in.items().size());
        if (alerts != null) {
            alerts.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "pharmacy-prescription:" + p.getId(), null,
                    "pharmacy.dispense", "momsstaff://pharmacy", "PharmacyPrescription", p.getId());
        }
    }

    @Override
    @Transactional
    public void cancelPrescription(IncomingCancellation c, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "pharmacy.prescription-cancelled")) {
            return;
        }
        prescriptions.findByTenantIdAndHospitalIdAndPrescriptionId(scope.tenantId(), scope.hospitalId(), c.prescriptionId())
                .ifPresent(p -> {
                    if (p.getStatus() == RxStatus.PENDING) {
                        p.setStatus(RxStatus.CANCELLED);
                        p.setCancellationReason(c.reason());
                    } else {
                        log.warn("Cancellation ignored: prescription {} already {}", p.getId(), p.getStatus());
                    }
                });
    }

    @Override
    @Transactional
    public void discontinueItem(com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingItemDiscontinue event, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "pharmacy.item-discontinued")) {
            return;
        }
        prescriptions.findByTenantIdAndHospitalIdAndPrescriptionId(scope.tenantId(), scope.hospitalId(), event.prescriptionId())
                .ifPresent(p -> items.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream()
                        .filter(i -> event.prescriptionItemId().equals(i.getPrescriptionItemId()) && i.getDiscontinuedAt() == null)
                        .forEach(i -> {
                            i.setDiscontinuedAt(java.time.Instant.now());
                            i.setDiscontinueReason(event.reason());
                            log.info("Prescription item stopped by prescriber pharmacyItemId={}", i.getId());
                        }));
    }

    // ------------------------------------------------------------------ queue

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PharmacyPrescriptionResponse> queue(RxStatus status, UUID patientId, String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<PharmacyPrescription>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("patientId", patientId), Specs.search(q, "prescriptionNumber", "patientName", "patientUhid", "prescriberName"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(prescriptions, cappedEntityManager, PharmacyPrescription.class, spec, PageRequests.of(page, size, "issuedAt,asc", Set.of("issuedAt"), "issuedAt,asc"), rxMapper::toResponse);
    }

    @Override
    @Transactional // writes a clinical-access audit record
    public PrescriptionDetail prescription(UUID id) {
        Scope scope = scopes.hospitalScope();
        PharmacyPrescription p = prescriptions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACCESS, "PRESCRIPTION_VIEWED",
                "PharmacyPrescription", p.getId(), p.getPatientId(), null);
        return detail(p);
    }

    // ------------------------------------------------------------------ dispensing

    @Override
    @Transactional
    public DispensationDetail dispense(UUID prescriptionId, DispenseRequest r) {
        Scope scope = scopes.hospitalScope();
        PharmacyPrescription p = prescriptions.lockById(prescriptionId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Prescription"));
        if (p.getStatus() == RxStatus.CANCELLED || p.getStatus() == RxStatus.DISPENSED) {
            throw new InvalidStateTransitionException("PRESCRIPTION_CLOSED",
                    "This prescription is " + p.getStatus().name().toLowerCase().replace('_', ' ') + " and cannot be dispensed.");
        }
        PharmacyStore store = stores.findByIdAndTenantIdAndHospitalId(r.storeId(), scope.tenantId(), scope.hospitalId())
                .filter(s -> s.getStatus() == StoreStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy store"));
        Map<UUID, PharmacyPrescriptionItem> rxItems = items.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream()
                .collect(Collectors.toMap(PharmacyPrescriptionItem::getId, i -> i));
        Set<UUID> seen = new HashSet<>();
        for (DispenseLineRequest l : r.lines()) {
            if (!seen.add(l.prescriptionItemId())) {
                throw new BusinessRuleException("DUPLICATE_LINE", "Each prescription item can appear only once per dispensing.");
            }
            PharmacyPrescriptionItem item = rxItems.get(l.prescriptionItemId());
            if (item == null) {
                throw new ResourceNotFoundException("Prescription item");
            }
            if (item.getDiscontinuedAt() != null) {
                throw new BusinessRuleException("MEDICINE_DISCONTINUED", item.getMedicineName()
                        + " was stopped by the doctor and can no longer be dispensed on this prescription.");
            }
            int remaining = item.getQuantityPrescribed() - item.getQuantityDispensed();
            if (l.quantity() > remaining) {
                throw new BusinessRuleException("OVER_DISPENSE", remaining == 0
                        ? item.getMedicineName() + " has already been fully dispensed."
                        : "Only " + remaining + " unit(s) of " + item.getMedicineName() + " remain to be dispensed.");
            }
        }

        Dispensation d = new Dispensation();
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setDispensationNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "DSP"));
        d.setPrescription(p);
        d.setStore(store);
        d.setPatientId(p.getPatientId());
        d.setDispensedAt(Instant.now());
        d.setDispensedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        d.setStatus(DispensationStatus.COMPLETED);
        d.setCounsellingNotes(r.counsellingNotes());
        d.setTotalAmount(BigDecimal.ZERO);
        dispensations.save(d);

        LocalDate today = LocalDate.now();
        BigDecimal total = BigDecimal.ZERO;
        List<DispensationLine> created = new ArrayList<>();
        for (DispenseLineRequest l : r.lines()) {
            PharmacyPrescriptionItem item = rxItems.get(l.prescriptionItemId());
            for (Allocation a : allocate(scope, store, item, l, today)) {
                MedicineBatch b = a.batch();
                b.setQuantityOnHand(b.getQuantityOnHand() - a.quantity());
                if (b.getQuantityOnHand() == 0) {
                    b.setStatus(BatchStatus.EXHAUSTED);
                }
                stock.record(scope, b, StockTxnType.DISPENSE, -a.quantity(), "DISPENSATION", d.getId(), p.getPrescriptionNumber());
                DispensationLine line = new DispensationLine();
                line.setTenantId(scope.tenantId());
                line.setHospitalId(scope.hospitalId());
                line.setDispensation(d);
                line.setPrescriptionItem(item);
                line.setBatch(b);
                line.setMedicineName(item.getMedicineName());
                line.setBatchNumber(b.getBatchNumber());
                line.setExpiryDate(b.getExpiryDate());
                line.setQuantity(a.quantity());
                line.setReturnedQuantity(0);
                line.setUnitPrice(b.getSellingPrice());
                line.setGstPercent(b.getGstPercent());
                line.setLineAmount(b.getSellingPrice().multiply(BigDecimal.valueOf(a.quantity())).setScale(2, RoundingMode.HALF_UP));
                lines.save(line);
                created.add(line);
                total = total.add(line.getLineAmount());
            }
            item.setQuantityDispensed(item.getQuantityDispensed() + l.quantity());
        }
        d.setTotalAmount(total);
        refreshStatus(p, rxItems.values());

        for (DispensationLine line : created) {
            // MRP-inclusive selling price is billed as the unit price; GST is recorded for the tax invoice.
            charges.post(new ChargeRequest(ChargePublisher.key("DISPENSE_LINE", line.getId()), scope.tenantId(), scope.hospitalId(),
                    p.getPatientId(), p.getPatientName(), p.getPatientUhid(), p.getEncounterId(), p.getAdmissionId(),
                    "pharmacy-service", "DISPENSE_LINE", line.getId(), null, null,
                    line.getMedicineName() + " (Batch " + line.getBatchNumber() + ")", "PHARMACY",
                    BigDecimal.valueOf(line.getQuantity()), line.getUnitPrice(), line.getGstPercent(), null, false,
                    null, p.getPrescriberId(), d.getDispensedAt()));
        }
        publishDispenseTotals(scope, p, rxItems.values(), d.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "MEDICINES_DISPENSED",
                "Dispensation", d.getId(), p.getPatientId(), created.size() + " line(s)");
        log.info("Dispensed dispensationId={} prescription={} lines={} total={}", d.getId(), p.getPrescriptionNumber(), created.size(), total);
        if (stockAlerts != null) {
            stockAlerts.evaluate(scope.tenantId(), scope.hospitalId());   // low-stock / expiry, deduplicated
        }
        return detail(d);
    }

    /**
     * Chooses batches for one line: the pharmacist's batch if given (must be usable), otherwise FEFO across the
     * store's active batches. Batch rows are locked so concurrent dispensing cannot oversell.
     */
    private List<Allocation> allocate(Scope scope, PharmacyStore store, PharmacyPrescriptionItem item, DispenseLineRequest l, LocalDate today) {
        List<Allocation> out = new ArrayList<>();
        if (l.batchId() != null) {
            MedicineBatch b = batches.lockById(l.batchId(), scope.tenantId(), scope.hospitalId())
                    .filter(x -> x.getStore().getId().equals(store.getId()) && x.getMedicineId().equals(item.getMedicineId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Medicine batch"));
            if (b.getExpiryDate().isBefore(today) || b.getStatus() == BatchStatus.EXPIRED) {
                throw new BusinessRuleException("MEDICINE_BATCH_EXPIRED",
                        "Batch " + b.getBatchNumber() + " of " + item.getMedicineName() + " expired on " + b.getExpiryDate() + ".");
            }
            if (b.getStatus() != BatchStatus.ACTIVE) {
                throw new ResourceUnavailableException("BATCH_NOT_AVAILABLE", "Batch " + b.getBatchNumber() + " is " + b.getStatus().name().toLowerCase() + ".");
            }
            if (b.getQuantityOnHand() < l.quantity()) {
                throw new ResourceUnavailableException("INSUFFICIENT_STOCK",
                        "Insufficient medicine stock is available in batch " + b.getBatchNumber() + " (" + b.getQuantityOnHand() + " left).");
            }
            out.add(new Allocation(b, l.quantity()));
            return out;
        }
        int needed = l.quantity();
        for (MedicineBatch b : batches.lockAvailableFefo(store.getId(), item.getMedicineId())) {
            if (b.getExpiryDate().isBefore(today)) {
                continue; // expired but not yet swept by the nightly job: never dispense
            }
            int take = Math.min(needed, b.getQuantityOnHand());
            out.add(new Allocation(b, take));
            needed -= take;
            if (needed == 0) {
                break;
            }
        }
        if (needed > 0) {
            throw new ResourceUnavailableException("INSUFFICIENT_STOCK",
                    "Insufficient medicine stock is available for " + item.getMedicineName() + " (short by " + needed + ").");
        }
        return out;
    }

    // ------------------------------------------------------------------ returns

    @Override
    @Transactional
    public DispensationDetail processReturn(UUID dispensationId, ReturnRequest r) {
        Scope scope = scopes.hospitalScope();
        Dispensation d = dispensations.findByIdAndTenantIdAndHospitalId(dispensationId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Dispensation"));
        PharmacyPrescription p = prescriptions.lockById(d.getPrescription().getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
        Map<UUID, PharmacyPrescriptionItem> rxItems = items.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream()
                .collect(Collectors.toMap(PharmacyPrescriptionItem::getId, i -> i));
        LocalDate today = LocalDate.now();
        for (ReturnLineRequest rl : r.lines()) {
            DispensationLine line = lines.lockById(rl.dispensationLineId(), scope.tenantId(), scope.hospitalId())
                    .filter(x -> x.getDispensation().getId().equals(d.getId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Dispensation line"));
            int returnable = line.getQuantity() - line.getReturnedQuantity();
            if (rl.quantity() > returnable) {
                throw new BusinessRuleException("RETURN_EXCEEDS_DISPENSED",
                        "Only " + returnable + " unit(s) of " + line.getMedicineName() + " can be returned.");
            }
            line.setReturnedQuantity(line.getReturnedQuantity() + rl.quantity());
            MedicineBatch b = batches.lockById(line.getBatch().getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            b.setQuantityOnHand(b.getQuantityOnHand() + rl.quantity());
            if (b.getStatus() == BatchStatus.EXHAUSTED && !b.getExpiryDate().isBefore(today)) {
                b.setStatus(BatchStatus.ACTIVE);
            }
            stock.record(scope, b, StockTxnType.RETURN, rl.quantity(), "DISPENSATION_RETURN", d.getId(), r.reason());
            PharmacyPrescriptionItem item = rxItems.get(line.getPrescriptionItem().getId());
            item.setQuantityReturned(item.getQuantityReturned() + rl.quantity());
            // Credit the patient: a negative-quantity charge with its own idempotency key.
            UUID returnId = UUID.randomUUID();
            charges.post(new ChargeRequest(ChargePublisher.key("DISPENSE_RETURN", returnId), scope.tenantId(), scope.hospitalId(),
                    p.getPatientId(), p.getPatientName(), p.getPatientUhid(), p.getEncounterId(), p.getAdmissionId(),
                    "pharmacy-service", "DISPENSE_RETURN", returnId, null, null,
                    "Return: " + line.getMedicineName() + " (Batch " + line.getBatchNumber() + ")", "PHARMACY",
                    BigDecimal.valueOf(-rl.quantity()), line.getUnitPrice(), line.getGstPercent(), null, false,
                    null, p.getPrescriberId(), Instant.now(),
                    // Phase 24: the credit is linked to the dispensed charge, so billing credits the same visit and, if
                    // that charge is already invoiced, issues a credit note against the original invoice.
                    ChargePublisher.key("DISPENSE_LINE", line.getId())));
        }
        boolean allReturned = lines.findByDispensation_IdOrderByCreatedAtAsc(d.getId()).stream()
                .allMatch(l -> l.getReturnedQuantity().equals(l.getQuantity()));
        d.setStatus(allReturned ? DispensationStatus.RETURNED : DispensationStatus.PARTIALLY_RETURNED);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "MEDICINES_RETURNED",
                "Dispensation", d.getId(), p.getPatientId(), r.reason());
        log.info("Return processed dispensationId={} lines={}", d.getId(), r.lines().size());
        return detail(d);
    }

    @Override
    @Transactional(readOnly = true)
    public DispensationDetail dispensation(UUID dispensationId) {
        Scope scope = scopes.hospitalScope();
        return detail(dispensations.findByIdAndTenantIdAndHospitalId(dispensationId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Dispensation")));
    }

    // ------------------------------------------------------------------ helpers

    private void refreshStatus(PharmacyPrescription p, java.util.Collection<PharmacyPrescriptionItem> all) {
        boolean complete = all.stream().allMatch(i -> i.getQuantityDispensed() >= i.getQuantityPrescribed());
        p.setStatus(complete ? RxStatus.DISPENSED : RxStatus.PARTIALLY_DISPENSED);
    }

    private void publishDispenseTotals(Scope scope, PharmacyPrescription p, java.util.Collection<PharmacyPrescriptionItem> all, UUID dispensationId) {
        List<Map<String, Object>> totals = all.stream().map(i -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("prescriptionItemId", i.getPrescriptionItemId());
            m.put("totalDispensedQuantity", i.getQuantityDispensed());
            return m;
        }).toList();
        Map<String, Object> event = new HashMap<>();
        event.put("prescriptionId", p.getPrescriptionId());
        event.put("lines", totals);
        outbox.enqueue(new OutboxMessage("PRESCRIPTION_DISPENSED", "PharmacyPrescription", p.getId(), "treatment-service",
                "/api/v1/treatments/internal/dispensed", scope.tenantId(), scope.hospitalId(), "dispensed:" + dispensationId, event));
    }

    private PrescriptionDetail detail(PharmacyPrescription p) {
        return new PrescriptionDetail(rxMapper.toResponse(p),
                items.findByPrescription_IdOrderByCreatedAtAsc(p.getId()).stream().map(itemMapper::toResponse).toList(),
                dispensations.findByPrescription_IdOrderByDispensedAtAsc(p.getId()).stream().map(dispensationMapper::toResponse).toList());
    }

    private DispensationDetail detail(Dispensation d) {
        return new DispensationDetail(dispensationMapper.toResponse(d),
                lines.findByDispensation_IdOrderByCreatedAtAsc(d.getId()).stream().map(lineMapper::toResponse).toList());
    }

    private record Allocation(MedicineBatch batch, int quantity) {
    }
}
