package com.tattvamedha.moms.appointment.online;

import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Availability;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.AvailableDoctor;
import com.tattvamedha.moms.appointment.service.AppointmentService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-token-only availability for the public discovery API (healthcare-consumer-service). The caller names the
 * facility in X-Tenant-Id / X-Hospital-Id. Only slot times and free counts leave this service — never who booked.
 */
@RestController
public class InternalDiscoveryController {

    private final AppointmentService service;
    private final com.tattvamedha.moms.appointment.repository.DoctorScheduleRepository schedules;
    private final com.tattvamedha.moms.common.security.ScopeResolver scopes;

    public InternalDiscoveryController(AppointmentService service,
                                       com.tattvamedha.moms.appointment.repository.DoctorScheduleRepository schedules,
                                       com.tattvamedha.moms.common.security.ScopeResolver scopes) {
        this.service = service;
        this.schedules = schedules;
        this.scopes = scopes;
    }

    /** A doctor's weekly consulting sessions at the facility (current and future), with the consultation service. */
    @GetMapping("/api/v1/appointments/internal/discovery/sessions")
    @PreAuthorize("hasAuthority('internal.service')")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<Map<String, Object>> sessions(@RequestParam UUID doctorId) {
        var scope = scopes.hospitalScope();
        LocalDate today = LocalDate.now();
        return schedules.findByTenantIdAndHospitalIdAndDoctorIdAndStatus(scope.tenantId(), scope.hospitalId(), doctorId,
                        com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus.ACTIVE).stream()
                .filter(s -> s.getValidTo() == null || !s.getValidTo().isBefore(today))
                .sorted(java.util.Comparator.comparing((com.tattvamedha.moms.appointment.entity.DoctorSchedule s) -> s.getDayOfWeek().ordinal())
                        .thenComparing(com.tattvamedha.moms.appointment.entity.DoctorSchedule::getStartTime))
                .map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("scheduleId", s.getId());
                    m.put("day", s.getDayOfWeek().name());
                    m.put("startTime", s.getStartTime());
                    m.put("endTime", s.getEndTime());
                    m.put("slotMinutes", s.getSlotMinutes());
                    m.put("location", s.getLocationLabel() != null ? s.getLocationLabel() : s.getLocation());
                    m.put("departmentId", s.getDepartmentId());
                    m.put("consultationServiceId", s.getConsultationServiceId());
                    m.put("validFrom", s.getValidFrom());
                    m.put("validTo", s.getValidTo());
                    return m;
                }).toList();
    }

    @GetMapping("/api/v1/appointments/internal/discovery/doctors")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<AvailableDoctor> doctors(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.availableDoctors(null, date);
    }

    @GetMapping("/api/v1/appointments/internal/discovery/availability")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<Availability> availability(@RequestParam UUID doctorId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.availability(doctorId, date);
    }

    /** For each doctor: the first date (from {@code from}, up to {@code days} days ahead) with a bookable slot. */
    @GetMapping("/api/v1/appointments/internal/discovery/next-available")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<Map<String, Object>> nextAvailable(@RequestParam String doctorIds,
                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam(defaultValue = "14") int days) {
        int span = Math.max(1, Math.min(30, days));
        List<Map<String, Object>> out = new ArrayList<>();
        for (String raw : doctorIds.split(",")) {
            if (raw.isBlank()) continue;
            UUID doctor = UUID.fromString(raw.trim());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("doctorId", doctor);
            m.put("date", null);
            m.put("time", null);
            outer:
            for (int d = 0; d < span; d++) {
                LocalDate day = from.plusDays(d);
                for (Availability a : service.availability(doctor, day)) {
                    for (var slot : a.slots()) {
                        if (slot.bookable()) {
                            m.put("date", day);
                            m.put("time", slot.startTime());
                            break outer;
                        }
                    }
                }
            }
            out.add(m);
            if (out.size() >= 100) break;
        }
        return out;
    }
}
