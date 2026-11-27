package com.tattvamedha.moms.appointment.controller;

import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Availability;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.AvailableDoctor;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.BookAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.CancelAppointmentRequest;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;
import com.tattvamedha.moms.appointment.service.AppointmentService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.common.selfservice.SelfServiceQueries;
import jakarta.validation.Valid;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MOMS Patient app. Every call is limited to patients linked to the signed-in app account; booking and cancelling go
 * through the same rules as the front desk (slots, tokens, double-booking protection, notifications).
 */
@RestController
@RequestMapping("/api/v1/appointments/me")
public class PatientAppAppointmentController {

    private static final Logger log = LoggerFactory.getLogger(PatientAppAppointmentController.class);
    private static final String COLUMNS = "id, hospital_id, patient_id, appointment_number, doctor_name, appointment_date, start_time, end_time, "
            + "visit_type, status, token_number, cancellation_reason, location_label";

    private final AppointmentService service;
    private final PatientSelfAccess access;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;

    public PatientAppAppointmentController(AppointmentService service, PatientSelfAccess access, ScopeResolver scopes, JdbcTemplate jdbc) {
        this.service = service;
        this.access = access;
        this.scopes = scopes;
        this.jdbc = jdbc;
    }

    public record PatientBookingRequest(@NotNull(message = "Choose the patient") UUID patientId,
                                        @NotNull(message = "Choose the hospital") UUID hospitalId,
                                        @NotNull(message = "Choose a doctor's session") UUID scheduleId,
                                        @NotNull @FutureOrPresent(message = "Choose today or a later date") LocalDate appointmentDate,
                                        @NotNull(message = "Choose a time slot") LocalTime startTime,
                                        VisitType visitType,
                                        @Size(max = 500) String reasonForVisit) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> mine(@RequestParam(required = false) UUID patientId,
                                                               @RequestParam(defaultValue = "false") boolean upcoming,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(upcoming
                ? SelfServiceQueries.page(jdbc, COLUMNS, "appointments",
                        "appointment_date >= current_date AND status IN ('BOOKED', 'CHECKED_IN', 'IN_CONSULTATION')",
                        access.select(patientId), "appointment_date, start_time, id", page, size)
                : SelfServiceQueries.page(jdbc, COLUMNS, "appointments", null, access.select(patientId),
                        "appointment_date DESC, start_time DESC, id", page, size));
    }

    @GetMapping("/doctors")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<AvailableDoctor>> doctors(@RequestParam UUID hospitalId, @RequestParam(required = false) UUID departmentId,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(scopes.asPatientApp(hospitalId, () -> service.availableDoctors(departmentId, date)));
    }

    @GetMapping("/availability")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<Availability>> availability(@RequestParam UUID hospitalId, @RequestParam UUID doctorId,
                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(scopes.asPatientApp(hospitalId, () -> service.availability(doctorId, date)));
    }

    @PostMapping("/book")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<AppointmentResponse> book(@Valid @RequestBody PatientBookingRequest r) {
        PatientSelfAccess.Link link = access.require(r.patientId());
        if (!scopes.tenantOfHospital(r.hospitalId()).equals(link.tenantId())) {
            throw new ResourceNotFoundException("PATIENT_NOT_REGISTERED_HERE",
                    "Your record is not with this hospital's organisation. Register at the hospital first.");
        }
        AppointmentResponse booked = scopes.asPatientApp(r.hospitalId(), () -> service.book(new BookAppointmentRequest(
                r.patientId(), r.scheduleId(), r.appointmentDate(), r.startTime(),
                r.visitType() == null ? VisitType.NEW : r.visitType(), BookingSource.PATIENT_PORTAL, null, r.reasonForVisit())));
        log.info("Appointment booked from patient app appointmentId={} userId={}", booked.id(), access.currentUser());
        return ApiResponse.ok("APPOINTMENT_BOOKED", "Your appointment is booked.", booked);
    }

    @PostMapping("/{appointmentId}/cancel")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<AppointmentResponse> cancel(@PathVariable UUID appointmentId, @Valid @RequestBody CancelAppointmentRequest r) {
        List<PatientSelfAccess.Link> links = access.links();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT hospital_id, tenant_id, patient_id FROM appointments WHERE id = ?", appointmentId);
        Map<String, Object> a = rows.isEmpty() ? null : rows.get(0);
        if (a == null || links.stream().noneMatch(l -> l.patientId().equals(a.get("patient_id")) && l.tenantId().equals(a.get("tenant_id")))) {
            throw new ResourceNotFoundException("APPOINTMENT_NOT_FOUND", "Appointment not found.");
        }
        AppointmentResponse cancelled = scopes.asPatientApp((UUID) a.get("hospital_id"), () -> service.cancel(appointmentId, r));
        log.info("Appointment cancelled from patient app appointmentId={} userId={}", appointmentId, access.currentUser());
        return ApiResponse.ok("APPOINTMENT_CANCELLED", "Your appointment is cancelled.", cancelled);
    }
}
