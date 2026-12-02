package com.tattvamedha.moms.treatment.service.impl;

import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.AdmissionOverview;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.AdmissionRef;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.LastEvent;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.MedicationLine;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.MedicationStatus;
import com.tattvamedha.moms.treatment.dto.MedicationStatusDtos.NursingStatus;
import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.Infusion;
import com.tattvamedha.moms.treatment.entity.MedicationAdministration;
import com.tattvamedha.moms.treatment.entity.MedicationDoseTask;
import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus;
import com.tattvamedha.moms.treatment.entity.enums.InfusionStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
import com.tattvamedha.moms.treatment.repository.ClinicalOrderRepository;
import com.tattvamedha.moms.treatment.repository.InfusionRepository;
import com.tattvamedha.moms.treatment.repository.MedicationAdministrationRepository;
import com.tattvamedha.moms.treatment.repository.MedicationDoseTaskRepository;
import com.tattvamedha.moms.treatment.repository.PrescriptionItemRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 23: the doctor's view of an admission's medicines — order status, pharmacy status and nursing administration
 * status side by side — and the per-patient counts of the ward-round list. Reads only; the nursing engine
 * ({@link NursingCareService}) stays the only place that creates or changes dose tasks.
 */
@Service
public class MedicationStatusService {

    private static final Set<OrderType> INVESTIGATIONS = EnumSet.of(OrderType.LAB, OrderType.RADIOLOGY, OrderType.PROCEDURE);
    private static final Set<OrderStatus> OPEN_ORDERS = EnumSet.of(OrderStatus.ORDERED, OrderStatus.IN_PROGRESS);
    private static final Set<InfusionStatus> OPEN_INFUSIONS = EnumSet.of(InfusionStatus.RUNNING, InfusionStatus.PAUSED);

    private final PrescriptionItemRepository items;
    private final MedicationDoseTaskRepository tasks;
    private final MedicationAdministrationRepository administrations;
    private final InfusionRepository infusions;
    private final ClinicalOrderRepository orders;
    private final NursingCareService nursing;
    private final ScopeResolver scopes;

    public MedicationStatusService(PrescriptionItemRepository items, MedicationDoseTaskRepository tasks,
                                   MedicationAdministrationRepository administrations, InfusionRepository infusions,
                                   ClinicalOrderRepository orders, NursingCareService nursing, ScopeResolver scopes) {
        this.items = items;
        this.tasks = tasks;
        this.administrations = administrations;
        this.infusions = infusions;
        this.orders = orders;
        this.nursing = nursing;
        this.scopes = scopes;
    }

    /** Order status of a line, from the order itself (never from pharmacy or nursing). */
    static String orderStatus(PrescriptionItem i, Instant now) {
        if (i.getPrescription().getStatus() == PrescriptionStatus.CANCELLED) {
            return "CANCELLED";
        }
        if (i.getDiscontinuedAt() != null) {
            return "DISCONTINUED";
        }
        if (i.getStopAt() != null && !i.getStopAt().isAfter(now)) {
            return "COMPLETED";
        }
        return i.getHeldAt() != null ? "ON_HOLD" : "ACTIVE";
    }

    /** Pharmacy status from the quantities pharmacy reported (dispensed is not given). */
    static String pharmacyStatus(PrescriptionItem i) {
        if (i.getPrescription().getStatus() == PrescriptionStatus.CANCELLED) {
            return "CANCELLED";
        }
        int dispensed = i.getDispensedQuantity() == null ? 0 : i.getDispensedQuantity();
        if (i.getQuantity() == null || i.getQuantity() <= 0) {
            return dispensed > 0 ? "DISPENSED" : "NOT_APPLICABLE";
        }
        return dispensed <= 0 ? "PENDING" : dispensed < i.getQuantity() ? "PARTIALLY_DISPENSED" : "DISPENSED";
    }

    @Transactional
    public MedicationStatus medicationStatus(UUID admissionId, UUID encounterId) {
        Scope scope = scopes.hospitalScope();
        Map<UUID, UUID> byEncounter = encounterId == null ? Map.of() : Map.of(encounterId, admissionId);
        nursing.ensureScheduled(scope.tenantId(), scope.hospitalId(), byEncounter, List.of(admissionId)); // due doses exist
        Instant now = nursing.now();
        List<PrescriptionItem> lines = items.allForAdmissions(scope.tenantId(), scope.hospitalId(), List.of(admissionId),
                encounters(encounterId));
        List<UUID> ids = lines.stream().map(PrescriptionItem::getId).toList();
        Map<UUID, List<MedicationDoseTask>> doses = ids.isEmpty() ? Map.of() : tasks.inWindow(scope.tenantId(), scope.hospitalId(),
                        List.of(admissionId), Instant.EPOCH, now.plus(Duration.ofDays(2))).stream()
                .collect(Collectors.groupingBy(t -> t.getItem().getId()));
        Map<UUID, List<MedicationAdministration>> given = ids.isEmpty() ? Map.of()
                : administrations.findByItem_IdInOrderByAdministeredAtDesc(ids).stream()
                .filter(a -> a.getEnteredInErrorAt() == null)
                .collect(Collectors.groupingBy(a -> a.getItem().getId()));
        Map<UUID, Infusion> latestInfusion = new HashMap<>();
        for (Infusion f : infusions.forAdmissions(scope.tenantId(), scope.hospitalId(), List.of(admissionId))) {
            latestInfusion.merge(f.getItem().getId(), f, (a, b) -> a.getStartedAt().isAfter(b.getStartedAt()) ? a : b);
        }
        List<MedicationLine> out = new ArrayList<>();
        for (PrescriptionItem i : lines) {
            out.add(line(i, doses.getOrDefault(i.getId(), List.of()), given.getOrDefault(i.getId(), List.of()),
                    latestInfusion.get(i.getId()), now));
        }
        // Phase 25: flag a medicine active from more than one prescriber (no interaction checking: no database exists).
        Map<String, java.util.Set<UUID>> activeBy = new HashMap<>();
        for (MedicationLine l : out) {
            if ("ACTIVE".equals(l.orderStatus()) || "ON_HOLD".equals(l.orderStatus())) {
                activeBy.computeIfAbsent(l.medicineName().toLowerCase(), k -> new java.util.HashSet<>()).add(l.prescriberId());
            }
        }
        out.replaceAll(l -> ("ACTIVE".equals(l.orderStatus()) || "ON_HOLD".equals(l.orderStatus()))
                && activeBy.getOrDefault(l.medicineName().toLowerCase(), java.util.Set.of()).size() > 1 ? l.withAlsoActive(true) : l);
        return new MedicationStatus(admissionId, now, out);
    }

    private MedicationLine line(PrescriptionItem i, List<MedicationDoseTask> doses, List<MedicationAdministration> events,
                                Infusion infusion, Instant now) {
        long dueNow = 0, overdue = 0, cancelled = 0;
        Instant next = null;
        for (MedicationDoseTask t : doses) {
            if (t.getStatus() == DoseTaskStatus.CANCELLED) {
                cancelled++;
            } else if (t.getStatus() == DoseTaskStatus.SCHEDULED) {
                if (t.getDueAt().isBefore(now.minus(NursingCareService.OVERDUE_AFTER))) {
                    overdue++;
                } else if (!t.getDueAt().isAfter(now.plus(Duration.ofMinutes(30)))) {
                    dueNow++;
                } else if (next == null || t.getDueAt().isBefore(next)) {
                    next = t.getDueAt();
                }
            }
        }
        // Counts come from recorded administrations (entered-in-error excluded), never from the schedule.
        Map<String, Long> byOutcome = events.stream().collect(Collectors.groupingBy(a -> a.getOutcome().name(), Collectors.counting()));
        MedicationAdministration lastEvent = events.stream().max(Comparator.comparing(MedicationAdministration::getAdministeredAt)).orElse(null);
        LastEvent last = lastEvent == null ? null : new LastEvent(lastEvent.getOutcome().name(), lastEvent.getAdministeredAt(),
                lastEvent.getAdministeredByName(), lastEvent.getReason());
        NursingStatus n = new NursingStatus(byOutcome.getOrDefault("GIVEN", 0L), byOutcome.getOrDefault("HELD", 0L),
                byOutcome.getOrDefault("REFUSED", 0L), byOutcome.getOrDefault("MISSED", 0L), cancelled, dueNow, overdue, next, last,
                infusion == null ? null : infusion.getStatus().name(), infusion == null ? null : infusion.getStartedAt());
        String status = orderStatus(i, now);
        String reason = switch (status) {
            case "ON_HOLD" -> i.getHoldReason();
            case "DISCONTINUED" -> i.getDiscontinueReason();
            case "CANCELLED" -> i.getPrescription().getCancellationReason();
            default -> null;
        };
        boolean timesMissing = !i.isPrn() && !i.isInfusion() && (i.getAdministrationTimes() == null || i.getAdministrationTimes().isBlank());
        return new MedicationLine(i.getId(), i.getPrescription().getId(), i.getPrescription().getPrescriptionNumber(),
                i.getPrescription().getEncounter().getId(), i.getMedicineName(), i.getStrength(), i.getDosageForm(), i.getDose(),
                i.getRoute() == null ? null : i.getRoute().name(), i.getFrequency(), i.getAdministrationTimes(), i.isPrn(),
                i.getPrnInstructions(), i.isInfusion(), i.getInfusionRate(), i.getInfusionVolume(), i.getStartAt(), i.getStopAt(),
                i.getDurationDays(), i.getInstructions(), i.getPrescription().getPrescriberId(), i.getPrescription().getPrescriberName(),
                i.getPrescription().getIssuedAt(), status, reason, timesMissing, pharmacyStatus(i), i.getQuantity(),
                i.getDispensedQuantity(), n, i.getPrescription().getEncounter().getDepartmentName(), i.getPrescription().getProblemId(), false);
    }

    /** Counts for the doctor's ward-round list (one call for the whole list). */
    @Transactional
    public List<AdmissionOverview> overview(List<AdmissionRef> refs) {
        Scope scope = scopes.hospitalScope();
        if (refs.isEmpty()) {
            return List.of();
        }
        Map<UUID, UUID> byEncounter = new HashMap<>();
        refs.stream().filter(r -> r.encounterId() != null).forEach(r -> byEncounter.put(r.encounterId(), r.admissionId()));
        List<UUID> admissionIds = refs.stream().map(AdmissionRef::admissionId).distinct().toList();
        nursing.ensureScheduled(scope.tenantId(), scope.hospitalId(), byEncounter, admissionIds);
        Instant now = nursing.now();
        Instant dayAgo = now.minus(Duration.ofHours(24));
        Map<UUID, long[]> c = new HashMap<>();
        admissionIds.forEach(a -> c.put(a, new long[11]));
        List<PrescriptionItem> lines = items.allForAdmissions(scope.tenantId(), scope.hospitalId(), admissionIds, encounters(byEncounter.keySet()));
        for (PrescriptionItem i : lines) {
            UUID a = admissionOf(i, byEncounter);
            if (a == null || !c.containsKey(a)) {
                continue;
            }
            String s = orderStatus(i, now);
            if ("ACTIVE".equals(s)) {
                c.get(a)[0]++;
            } else if ("ON_HOLD".equals(s)) {
                c.get(a)[1]++;
            }
        }
        for (MedicationDoseTask t : tasks.inWindow(scope.tenantId(), scope.hospitalId(), admissionIds, dayAgo, now.plus(Duration.ofHours(12)))) {
            long[] x = c.get(t.getAdmissionId());
            if (x == null || t.getStatus() != DoseTaskStatus.SCHEDULED) {
                continue;
            }
            if (t.getDueAt().isBefore(now.minus(NursingCareService.OVERDUE_AFTER))) {
                x[3]++;
            } else if (!t.getDueAt().isAfter(now.plus(Duration.ofMinutes(30)))) {
                x[2]++;
            }
        }
        List<UUID> itemIds = lines.stream().map(PrescriptionItem::getId).toList();
        if (!itemIds.isEmpty()) {
            for (MedicationAdministration m : administrations.findByItem_IdInOrderByAdministeredAtDesc(itemIds)) {
                long[] x = m.getAdmissionId() == null ? null : c.get(m.getAdmissionId());
                if (x == null || m.getEnteredInErrorAt() != null || m.getAdministeredAt().isBefore(dayAgo)) {
                    continue;
                }
                switch (m.getOutcome()) {
                    case GIVEN -> x[4]++;
                    case HELD -> x[5]++;
                    case REFUSED -> x[6]++;
                    case MISSED -> x[7]++;
                }
            }
        }
        for (Infusion f : infusions.forAdmissions(scope.tenantId(), scope.hospitalId(), admissionIds)) {
            if (OPEN_INFUSIONS.contains(f.getStatus()) && c.containsKey(f.getAdmissionId())) {
                c.get(f.getAdmissionId())[8]++;
            }
        }
        for (ClinicalOrder o : orders.forAdmissions(scope.tenantId(), scope.hospitalId(), admissionIds, encounters(byEncounter.keySet()))) {
            UUID a = o.getEncounter().getAdmissionId() != null ? o.getEncounter().getAdmissionId() : byEncounter.get(o.getEncounter().getId());
            long[] x = a == null ? null : c.get(a);
            if (x == null || !INVESTIGATIONS.contains(o.getOrderType())) {
                continue;
            }
            if (OPEN_ORDERS.contains(o.getStatus())) {
                x[9]++;
            } else if (o.getStatus() == OrderStatus.COMPLETED && o.getCompletedAt() != null && o.getCompletedAt().isAfter(now.minus(Duration.ofHours(48)))) {
                x[10]++;
            }
        }
        return admissionIds.stream().map(a -> {
            long[] x = c.get(a);
            return new AdmissionOverview(a, x[0], x[1], x[2], x[3], x[4], x[5], x[6], x[7], x[8], x[9], x[10]);
        }).toList();
    }

    private static UUID admissionOf(PrescriptionItem i, Map<UUID, UUID> byEncounter) {
        UUID a = i.getPrescription().getEncounter().getAdmissionId();
        return a != null ? a : byEncounter.get(i.getPrescription().getEncounter().getId());
    }

    private static java.util.Collection<UUID> encounters(UUID encounterId) {
        return encounterId == null ? List.of(new UUID(0, 0)) : List.of(encounterId);
    }

    private static java.util.Collection<UUID> encounters(java.util.Collection<UUID> ids) {
        return ids.isEmpty() ? List.of(new UUID(0, 0)) : ids;
    }
}
