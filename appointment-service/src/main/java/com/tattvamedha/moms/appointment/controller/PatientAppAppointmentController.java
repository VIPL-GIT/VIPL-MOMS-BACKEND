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
            + "visit_type, status, token_number, cancellation_reason, location_label, doctor_id, department_id, consultation_fee, "
            + "hold_expires_at, payment_status, payment_reference";

    private final AppointmentService service;
    private final PatientSelfAccess access;
    private final ScopeResolver scopes;
    private final JdbcTemplate jdbc;
    private final com.tattvamedha.moms.appointment.online.OnlineBookingClients online;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient references;
    private final java.time.Duration paymentHold;

    public PatientAppAppointmentController(AppointmentService service, PatientSelfAccess access, ScopeResolver scopes, JdbcTemplate jdbc,
                                           com.tattvamedha.moms.appointment.online.OnlineBookingClients online,
                                           com.tattvamedha.moms.common.client.ReferenceDataClient references,
                                           @org.springframework.beans.factory.annotation.Value("${moms.booking.payment-hold-minutes:10}") long holdMinutes) {
        this.service = service;
        this.access = access;
        this.scopes = scopes;
        this.jdbc = jdbc;
        this.online = online;
        this.references = references;
        this.paymentHold = java.time.Duration.ofMinutes(Math.max(2, Math.min(60, holdMinutes)));
    }

    public record PatientRescheduleRequest(@NotNull(message = "Choose a doctor's session") UUID scheduleId,
                                           @NotNull @FutureOrPresent(message = "Choose today or a later date") LocalDate appointmentDate,
                                           @NotNull(message = "Choose a time slot") LocalTime startTime,
                                           @Size(max = 300) String reason) {
    }

    public record PatientBookingRequest(@NotNull(message = "Choose the patient") UUID patientId,
                                        @NotNull(message = "Choose the hospital") UUID hospitalId,
                                        @NotNull(message = "Choose a doctor's session") UUID scheduleId,
                                        @NotNull @FutureOrPresent(message = "Choose today or a later date") LocalDate appointmentDate,
                                        @NotNull(message = "Choose a time slot") LocalTime startTime,
                                        VisitType visitType,
                                        @Size(max = 500) String reasonForVisit,
                                        Boolean payOnline) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> mine(@RequestParam(required = false) UUID patientId,
                                                               @RequestParam(defaultValue = "false") boolean upcoming,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(upcoming
                ? SelfServiceQueries.page(jdbc, COLUMNS, "appointments",
                        "appointment_date >= current_date AND status IN ('PENDING_PAYMENT', 'BOOKED', 'CHECKED_IN', 'IN_CONSULTATION')",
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
        // Online booking must be switched on for this hospital (platform → organisation → hospital); checked here,
        // on the server, whatever the app showed.
        Map<String, Object> settings = online.bookingSettings(link.tenantId(), r.hospitalId());
        if (!com.tattvamedha.moms.appointment.online.OnlineBookingClients.flag(settings, "onlineBooking")) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("ONLINE_BOOKING_OFF",
                    "This hospital does not take online bookings at the moment. Please call or visit the hospital.");
        }
        boolean paymentOn = com.tattvamedha.moms.appointment.online.OnlineBookingClients.flag(settings, "onlinePayment");
        boolean required = com.tattvamedha.moms.appointment.online.OnlineBookingClients.flag(settings, "paymentRequired");
        if (Boolean.TRUE.equals(r.payOnline()) && !paymentOn) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("ONLINE_PAYMENT_OFF",
                    "Online payment is not available at this hospital. You can pay at the hospital.");
        }
        java.time.Duration hold = required || Boolean.TRUE.equals(r.payOnline()) ? paymentHold : null;
        AppointmentResponse booked = scopes.asPatientApp(r.hospitalId(), () -> service.bookOnline(new BookAppointmentRequest(
                r.patientId(), r.scheduleId(), r.appointmentDate(), r.startTime(),
                r.visitType() == null ? VisitType.NEW : r.visitType(), BookingSource.PATIENT_PORTAL, null, r.reasonForVisit()),
                new AppointmentService.OnlineBooking(access.currentUser(), hold)));
        log.info("Appointment booked from patient app appointmentId={} status={} userId={}", booked.id(), booked.status(), access.currentUser());
        if (booked.status() == com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus.PENDING_PAYMENT) {
            return ApiResponse.ok("APPOINTMENT_HELD", "Your slot is held. Complete the payment to confirm it.", booked);
        }
        return ApiResponse.ok("APPOINTMENT_BOOKED", "Your appointment is booked.", booked);
    }

    @PostMapping("/{appointmentId}/cancel")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<AppointmentResponse> cancel(@PathVariable UUID appointmentId, @Valid @RequestBody CancelAppointmentRequest r) {
        Map<String, Object> a = owned(appointmentId);
        AppointmentResponse cancelled = scopes.asPatientApp((UUID) a.get("hospital_id"), () -> service.cancel(appointmentId, r));
        log.info("Appointment cancelled from patient app appointmentId={} userId={}", appointmentId, access.currentUser());
        return ApiResponse.ok("APPOINTMENT_CANCELLED", "Your appointment is cancelled.", cancelled);
    }

    /** Starts (or resumes) the online payment of a held booking; returns the payment to complete at the gateway. */
    @PostMapping("/{appointmentId}/payment")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<Map<String, Object>> startPayment(@PathVariable UUID appointmentId) {
        Map<String, Object> a = owned(appointmentId);
        if (!"PENDING_PAYMENT".equals(a.get("status"))) {
            throw new com.tattvamedha.moms.common.exception.InvalidStateTransitionException("This booking is not waiting for payment.");
        }
        java.time.Instant until = a.get("hold_expires_at") == null ? null : ((java.sql.Timestamp) a.get("hold_expires_at")).toInstant();
        if (until == null || until.isBefore(java.time.Instant.now())) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("HOLD_EXPIRED",
                    "The time to pay for this slot has run out. Please book again.");
        }
        UUID tenant = (UUID) a.get("tenant_id");
        UUID hospital = (UUID) a.get("hospital_id");
        java.math.BigDecimal amount = (java.math.BigDecimal) a.get("consultation_fee");
        UUID serviceId = (UUID) a.get("consultation_service_id");
        if (serviceId != null) {
            var price = scopes.asPatientApp(hospital, () -> references.price(scopes.hospitalScope(), serviceId, "GENERAL", (LocalDate) null));
            java.math.BigDecimal tax = price.taxPercent() == null ? java.math.BigDecimal.ZERO : price.taxPercent();
            amount = price.unitPrice().add(price.unitPrice().multiply(tax).divide(java.math.BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP));
        }
        Map<String, Object> intent = online.createIntent(tenant, hospital, appointmentId, (UUID) a.get("patient_id"), access.currentUser(),
                amount, "Consultation " + a.get("appointment_number"), until);
        scopes.asPatientApp(hospital, () -> service.paymentStarted(appointmentId, UUID.fromString(String.valueOf(intent.get("intentId")))));
        log.info("Online payment started appointmentId={} intentId={}", appointmentId, intent.get("intentId"));
        return ApiResponse.ok(intent);
    }

    /** Confirms a held booking once the gateway reports the payment as successful (checked with billing, not trusted from the app). */
    @PostMapping("/{appointmentId}/payment/confirm")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<AppointmentResponse> confirmPayment(@PathVariable UUID appointmentId) {
        Map<String, Object> a = owned(appointmentId);
        UUID intentId = (UUID) a.get("payment_intent_id");
        if (intentId == null) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PAYMENT_NOT_STARTED", "No payment was started for this booking.");
        }
        UUID tenant = (UUID) a.get("tenant_id");
        UUID hospital = (UUID) a.get("hospital_id");
        Map<String, Object> intent = online.intent(tenant, hospital, intentId);
        String status = String.valueOf(intent.get("status"));
        if (!"SUCCEEDED".equals(status)) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PAYMENT_NOT_COMPLETED",
                    "FAILED".equals(status) ? "The payment did not go through. You can try again before the hold runs out."
                            : "The payment has not been completed yet.");
        }
        if ("PAID".equals(a.get("payment_status"))) {
            return ApiResponse.ok(scopes.asPatientApp(hospital, () -> service.get(appointmentId)));
        }
        if (!"PENDING_PAYMENT".equals(a.get("status"))) {
            // Paid after the hold had already been released: give the money back.
            online.refund(tenant, hospital, intentId, "Paid after the slot hold expired");
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("PAYMENT_TOO_LATE",
                    "The slot was released before the payment completed. The amount will be refunded. Please book again.");
        }
        AppointmentResponse confirmed = service.paymentSucceeded(appointmentId, intentId, (String) intent.get("reference"));
        return ApiResponse.ok("APPOINTMENT_BOOKED", "Payment received. Your appointment is confirmed.", confirmed);
    }

    /** Moves the patient's own booked appointment to another slot of the same hospital. */
    @PostMapping("/{appointmentId}/reschedule")
    @PreAuthorize("hasAuthority('patient.self.book')")
    public ApiResponse<AppointmentResponse> reschedule(@PathVariable UUID appointmentId, @Valid @RequestBody PatientRescheduleRequest r) {
        Map<String, Object> a = owned(appointmentId);
        UUID hospital = (UUID) a.get("hospital_id");
        Map<String, Object> settings = online.bookingSettings((UUID) a.get("tenant_id"), hospital);
        if (!com.tattvamedha.moms.appointment.online.OnlineBookingClients.flag(settings, "onlineBooking")) {
            throw new com.tattvamedha.moms.common.exception.BusinessRuleException("ONLINE_BOOKING_OFF",
                    "This hospital does not take online changes at the moment. Please call the hospital to reschedule.");
        }
        String reason = r.reason() == null || r.reason().isBlank() ? "Rescheduled by the patient online" : r.reason().trim();
        AppointmentResponse moved = scopes.asPatientApp(hospital, () -> service.reschedule(appointmentId,
                new com.tattvamedha.moms.appointment.dto.AppointmentDtos.RescheduleAppointmentRequest(r.scheduleId(), r.appointmentDate(), r.startTime(), reason)));
        log.info("Appointment rescheduled from patient app from={} to={} userId={}", appointmentId, moved.id(), access.currentUser());
        return ApiResponse.ok("APPOINTMENT_RESCHEDULED", "Your appointment has been moved.", moved);
    }

    /** The appointment, if it belongs to a patient linked to the signed-in account; otherwise "not found". */
    private Map<String, Object> owned(UUID appointmentId) {
        List<PatientSelfAccess.Link> links = access.links();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, hospital_id, tenant_id, patient_id, status, appointment_number, "
                + "consultation_fee, consultation_service_id, hold_expires_at, payment_intent_id, payment_status FROM appointments WHERE id = ?", appointmentId);
        Map<String, Object> a = rows.isEmpty() ? null : rows.get(0);
        if (a == null || links.stream().noneMatch(l -> l.patientId().equals(a.get("patient_id")) && l.tenantId().equals(a.get("tenant_id")))) {
            throw new ResourceNotFoundException("APPOINTMENT_NOT_FOUND", "Appointment not found.");
        }
        return a;
    }
}
