package com.tattvamedha.moms.appointment.service.impl;

import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Availability;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.AvailableDoctor;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.BookAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.CancelAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.EncounterLinkEvent;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.RescheduleAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Slot;
import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;
import com.tattvamedha.moms.appointment.entity.Appointment;
import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import com.tattvamedha.moms.appointment.entity.ScheduleException;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.mapper.AppointmentMapper;
import com.tattvamedha.moms.appointment.repository.AppointmentRepository;
import com.tattvamedha.moms.appointment.repository.DoctorScheduleRepository;
import com.tattvamedha.moms.appointment.repository.ScheduleExceptionRepository;
import com.tattvamedha.moms.appointment.service.AppointmentService;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PatientRef;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ResourceUnavailableException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.ChargePublisher;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import com.tattvamedha.moms.common.outbox.IdempotencyGuard;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AppointmentServiceImpl implements AppointmentService {

    /** Staff types that can hold an OPD schedule (same list as schedule creation). */
    static final List<String> SCHEDULABLE_TYPES = List.of("DOCTOR", "THERAPIST", "PHYSIOTHERAPIST", "DIETITIAN", "COUNSELLOR");


    /** Statuses that occupy capacity in a slot. */
    static final Set<AppointmentStatus> LIVE = EnumSet.of(AppointmentStatus.PENDING_PAYMENT, AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN,
            AppointmentStatus.IN_CONSULTATION, AppointmentStatus.COMPLETED);
    private static final Set<String> SORTABLE = Set.of("appointmentDate", "startTime", "createdAt", "tokenNumber");

    private final AppointmentRepository appointments;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private final DoctorScheduleRepository schedules;
    private final ScheduleExceptionRepository exceptions;
    private final AppointmentMapper mapper;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final ChargePublisher charges;
    private final NotificationPublisher notifications;
    private final IdempotencyGuard idempotency;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.appointment.online.HospitalInfo hospitalInfo;
    private final ZoneId hospitalZone;
    private final Clock clock;

    public AppointmentServiceImpl(AppointmentRepository appointments, DoctorScheduleRepository schedules,
                                  ScheduleExceptionRepository exceptions, AppointmentMapper mapper,
                                  ReferenceDataClient references, ScopeResolver scopes, DocumentNumberService numbers,
                                  AuditPublisher audit, ChargePublisher charges, NotificationPublisher notifications,
                                  IdempotencyGuard idempotency,
                                  @Value("${moms.hospital.default-zone:Asia/Kolkata}") String zone) {
        this.appointments = appointments;
        this.schedules = schedules;
        this.exceptions = exceptions;
        this.mapper = mapper;
        this.references = references;
        this.scopes = scopes;
        this.numbers = numbers;
        this.audit = audit;
        this.charges = charges;
        this.notifications = notifications;
        this.idempotency = idempotency;
        this.hospitalZone = ZoneId.of(zone);
        this.clock = Clock.system(hospitalZone);
    }

    // ------------------------------------------------------------------ availability

    @Override
    @Transactional(readOnly = true)
    public List<AvailableDoctor> availableDoctors(UUID departmentId, LocalDate date) {
        Scope scope = scopes.hospitalScope();
        Map<UUID, AvailableDoctor> byDoctor = new LinkedHashMap<>();
        List<DoctorSchedule> candidates = schedules.findByTenantIdAndHospitalIdAndStatus(scope.tenantId(), scope.hospitalId(), ScheduleStatus.ACTIVE).stream()
                .filter(s -> departmentId == null || s.getDepartmentId().equals(departmentId))
                .filter(s -> date == null || (appliesOn(s, date)))
                .toList();
        // A schedule outlives staff changes: only offer doctors who are still active and still assigned to this
        // hospital and the schedule's department (one lookup for the whole list).
        java.util.Set<UUID> eligible = new java.util.HashSet<>();
        candidates.stream().collect(java.util.stream.Collectors.groupingBy(DoctorSchedule::getDepartmentId,
                        java.util.stream.Collectors.mapping(DoctorSchedule::getDoctorId, java.util.stream.Collectors.toSet())))
                .forEach((dept, ids) -> eligible.addAll(references.eligibleClinicians(scope, ids, dept, SCHEDULABLE_TYPES)));
        candidates.stream()
                .filter(s -> eligible.contains(s.getDoctorId()))
                .sorted(Comparator.comparing(DoctorSchedule::getDoctorName))
                .forEach(s -> byDoctor.compute(s.getDoctorId(), (k, v) -> {
                    List<String> days = new ArrayList<>(v == null ? List.of() : v.days());
                    if (!days.contains(s.getDayOfWeek().name())) {
                        days.add(s.getDayOfWeek().name());
                    }
                    return new AvailableDoctor(s.getDoctorId(), s.getDoctorName(), s.getDepartmentId(), days);
                }));
        return List.copyOf(byDoctor.values());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Availability> availability(UUID doctorId, LocalDate date) {
        Scope scope = scopes.hospitalScope();
        if (date == null) {
            throw new BusinessRuleException("DATE_REQUIRED", "Select a date to view availability.");
        }
        List<ScheduleException> blocks = exceptions.findByTenantIdAndHospitalIdAndDoctorIdAndExceptionDateAndActiveTrue(
                scope.tenantId(), scope.hospitalId(), doctorId, date);
        List<Appointment> booked = appointments.findActiveForDoctorOnDate(scope.tenantId(), scope.hospitalId(), doctorId, date, LIVE);
        LocalDate today = LocalDate.now(clock);
        LocalTime now = LocalTime.now(clock);
        return schedules.findByTenantIdAndHospitalIdAndDoctorIdAndStatus(scope.tenantId(), scope.hospitalId(), doctorId, ScheduleStatus.ACTIVE)
                .stream().filter(s -> appliesOn(s, date))
                .sorted(Comparator.comparing(DoctorSchedule::getStartTime))
                .map(s -> {
                    List<Slot> slots = new ArrayList<>();
                    long slotCount = java.time.Duration.between(s.getStartTime(), s.getEndTime()).toMinutes() / s.getSlotMinutes();
                    for (int i = 0; i < slotCount; i++) {
                        LocalTime start = s.getStartTime().plusMinutes((long) i * s.getSlotMinutes());
                        LocalTime end = start.plusMinutes(s.getSlotMinutes());
                        int count = (int) booked.stream().filter(a -> a.getStartTime().equals(start)).count();
                        String reason = null;
                        if (blocked(blocks, start, end)) {
                            reason = "Doctor unavailable";
                        } else if (date.isBefore(today) || (date.equals(today) && !end.isAfter(now))) {
                            reason = "Time has passed";
                        } else if (count >= s.getMaxPatientsPerSlot()) {
                            reason = "Fully booked";
                        }
                        slots.add(new Slot(start, end, s.getMaxPatientsPerSlot(), count,
                                Math.max(0, s.getMaxPatientsPerSlot() - count), reason == null, reason));
                    }
                    return new Availability(s.getId(), s.getDoctorId(), s.getDoctorName(), s.getDepartmentId(), date,
                            s.getLocationLabel() != null ? s.getLocationLabel() : s.getLocation(), s.getSlotMinutes(), slots, s.getRoomId());
                }).toList();
    }

    // ------------------------------------------------------------------ booking

    @Override
    @Transactional
    public AppointmentResponse book(BookAppointmentRequest request) {
        return bookOnline(request, null);
    }

    @Override
    @Transactional
    public AppointmentResponse bookOnline(BookAppointmentRequest request, OnlineBooking online) {
        Scope scope = scopes.hospitalScope();
        log.info("Booking appointment scheduleId={} date={} start={}", request.scheduleId(), request.appointmentDate(), request.startTime());
        // Remote validations first, so the schedule lock below is held only briefly.
        PatientRef patient = references.activePatient(scope, request.patientId());
        DoctorSchedule preview = schedules.findByIdAndTenantIdAndHospitalId(request.scheduleId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor schedule"));
        if (references.eligibleClinicians(scope, List.of(preview.getDoctorId()), preview.getDepartmentId(), SCHEDULABLE_TYPES).isEmpty()) {
            throw new BusinessRuleException("DOCTOR_NOT_AVAILABLE",
                    "The selected doctor is not available for this appointment. Choose another doctor or ask an administrator to check the doctor's assignment.");
        }
        PriceRef price = preview.getConsultationServiceId() == null ? null
                : references.price(scope, preview.getConsultationServiceId(), "GENERAL", request.appointmentDate());

        Appointment a = reserve(scope, request.scheduleId(), request.appointmentDate(), request.startTime(),
                request.patientId(), request.bookingSource());
        a.setPatientId(patient.patientId());
        a.setPatientName(patient.fullName());
        a.setPatientUhid(patient.uhid());
        a.setPatientMrn(patient.mrn());
        a.setPatientMobile(patient.mobile());
        a.setVisitType(request.visitType());
        a.setBookingSource(request.bookingSource());
        a.setPriority(request.priority() == null ? AppointmentPriority.NORMAL : request.priority());
        a.setReasonForVisit(request.reasonForVisit());
        if (price != null) {
            a.setConsultationServiceId(price.serviceId());
            a.setConsultationFee(price.unitPrice());
        }
        a.setAppointmentNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "APT"));
        if (online != null) {
            a.setBookedByUserId(online.userId());
            boolean chargeable = a.getConsultationFee() != null && a.getConsultationFee().signum() > 0;
            if (online.holdFor() != null && chargeable) {
                // Held for online payment: occupies the slot, but is not confirmed (and not announced) until paid.
                a.setStatus(AppointmentStatus.PENDING_PAYMENT);
                a.setHoldExpiresAt(Instant.now(clock).plus(online.holdFor()));
                a.setPaymentStatus("PENDING");
            } else {
                a.setPaymentStatus("PAY_AT_HOSPITAL");
            }
        }
        appointments.save(a);

        if (a.getStatus() == AppointmentStatus.PENDING_PAYMENT) {
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_HELD_FOR_PAYMENT",
                    "Appointment", a.getId(), a.getPatientId(), a.getAppointmentNumber() + " until " + a.getHoldExpiresAt());
            log.info("Appointment held for payment id={} until={}", a.getId(), a.getHoldExpiresAt());
            return mapper.toResponse(a);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_BOOKED",
                "Appointment", a.getId(), a.getPatientId(), a.getAppointmentNumber());
        notifications.send(scope.tenantId(), scope.hospitalId(), "APPOINTMENT_CONFIRMED", "appointment-booked:" + a.getId(),
                a.getPatientMobile(), null, notificationVariables(a, true), notificationMetadata(a), "Appointment", a.getId());
        log.info("Appointment booked id={} number={} doctorId={}", a.getId(), a.getAppointmentNumber(), a.getDoctorId());
        return mapper.toResponse(a);
    }

    /**
     * Allocates a slot position under a pessimistic lock on the doctor's schedule row. Concurrent bookings for the
     * same doctor serialize here; the partial unique index uk_appointments_slot_position is the final guarantee.
     */
    private Appointment reserve(Scope scope, UUID scheduleId, LocalDate date, LocalTime start, UUID patientId, BookingSource source) {
        DoctorSchedule s = schedules.lockById(scheduleId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor schedule"));
        if (s.getStatus() != ScheduleStatus.ACTIVE || !appliesOn(s, date)) {
            throw new ResourceUnavailableException("DOCTOR_UNAVAILABLE", "The doctor does not consult on the selected date.");
        }
        long offset = java.time.Duration.between(s.getStartTime(), start).toMinutes();
        LocalTime end = start.plusMinutes(s.getSlotMinutes());
        if (start.isBefore(s.getStartTime()) || end.isAfter(s.getEndTime()) || offset % s.getSlotMinutes() != 0) {
            throw new BusinessRuleException("INVALID_SLOT", "The selected time is not a valid slot for this schedule.");
        }
        // A doctor can work at several facilities of the organisation: bookings for the same doctor and day serialize
        // here whichever facility they are made at (the schedule-row lock covers only this facility), and a slot
        // that overlaps an appointment the doctor already has at another facility is refused.
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(CAST(:k AS text), 0))")
                .setParameter("k", scope.tenantId() + ":" + s.getDoctorId() + ":" + date).getSingleResult();
        if (appointments.doctorBusyElsewhere(scope.tenantId(), scope.hospitalId(), s.getDoctorId(), date, start, end, LIVE)) {
            throw new ResourceUnavailableException("DOCTOR_BOOKED_ELSEWHERE",
                    "The doctor is seeing patients at another facility at this time. Choose another time.");
        }
        LocalDate today = LocalDate.now(clock);
        if (date.equals(today) && !end.isAfter(LocalTime.now(clock)) && source != BookingSource.WALK_IN) {
            throw new BusinessRuleException("SLOT_IN_PAST", "The selected slot has already passed.");
        }
        List<ScheduleException> blocks = exceptions.findByTenantIdAndHospitalIdAndDoctorIdAndExceptionDateAndActiveTrue(
                scope.tenantId(), scope.hospitalId(), s.getDoctorId(), date);
        if (blocked(blocks, start, end)) {
            throw new ResourceUnavailableException("DOCTOR_UNAVAILABLE", "The doctor is unavailable at the selected time.");
        }
        List<Appointment> inSlot = appointments.findActiveForDoctorOnDate(scope.tenantId(), scope.hospitalId(), s.getDoctorId(), date, LIVE)
                .stream().filter(a -> a.getStartTime().equals(start)).toList();
        if (inSlot.size() >= s.getMaxPatientsPerSlot()) {
            throw new ResourceUnavailableException("APPOINTMENT_SLOT_FULL",
                    "An appointment already exists for this doctor and time slot.");
        }
        if (appointments.patientHasOverlap(scope.tenantId(), scope.hospitalId(), patientId, date, start, end, LIVE)) {
            throw new ResourceUnavailableException("PATIENT_ALREADY_BOOKED",
                    "The patient already has an appointment that overlaps this time.");
        }
        Set<Integer> used = new HashSet<>();
        inSlot.forEach(a -> used.add(a.getSlotSequence()));
        int sequence = 1;
        while (used.contains(sequence)) {
            sequence++;
        }
        Appointment a = new Appointment();
        a.setTenantId(scope.tenantId());
        a.setHospitalId(scope.hospitalId());
        a.setSchedule(s);
        // The location always follows the session: a rescheduled appointment takes the new session's room.
        a.setRoomId(s.getRoomId());
        a.setLocationLabel(s.getLocationLabel() != null ? s.getLocationLabel() : s.getLocation());
        a.setDoctorId(s.getDoctorId());
        a.setDoctorName(s.getDoctorName());
        a.setDepartmentId(s.getDepartmentId());
        a.setAppointmentDate(date);
        a.setStartTime(start);
        a.setEndTime(end);
        a.setSlotSequence(sequence);
        a.setStatus(AppointmentStatus.BOOKED);
        a.setChargePosted(false);
        return a;
    }

    // ------------------------------------------------------------------ read

    @Override
    @Transactional(readOnly = true)
    public AppointmentResponse get(UUID id) {
        return mapper.toResponse(find(scopes.hospitalScope(), id));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AppointmentResponse> list(LocalDate date, UUID doctorId, UUID departmentId, UUID patientId,
                                                  AppointmentStatus status, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Appointment>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("appointmentDate", date), Specs.eq("doctorId", doctorId), Specs.eq("departmentId", departmentId),
                Specs.eq("patientId", patientId), Specs.eq("status", status),
                Specs.search(q, "appointmentNumber", "patientName", "patientUhid", "patientMrn", "doctorName"));
        // A day view runs in clinic order; without a date the newest appointments come first (sorting two years of
        // OPD by time of day alone was meaningless and forced a full sort: measured 8 s at p50, docs/PERFORMANCE.md).
        String defaultSort = date != null ? "startTime,asc" : "appointmentDate,desc";
        var pageable = PageRequests.of(page, size, sort, SORTABLE, defaultSort);
        if (date == null && (sort == null || sort.isBlank())) {
            pageable = org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                    org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Order.desc("appointmentDate"),
                            org.springframework.data.domain.Sort.Order.desc("startTime"), org.springframework.data.domain.Sort.Order.desc("id")));
        }
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(appointments, entityManager, Appointment.class,
                spec, pageable, mapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponse> queue(UUID doctorId, LocalDate date) {
        Scope scope = scopes.hospitalScope();
        LocalDate day = date == null ? LocalDate.now(clock) : date;
        return appointments.findActiveForDoctorOnDate(scope.tenantId(), scope.hospitalId(), doctorId, day,
                        EnumSet.of(AppointmentStatus.CHECKED_IN, AppointmentStatus.IN_CONSULTATION)).stream()
                .sorted(Comparator.comparing((Appointment a) -> a.getStatus() != AppointmentStatus.IN_CONSULTATION)
                        .thenComparing(a -> a.getPriority() == AppointmentPriority.NORMAL)
                        .thenComparing(a -> a.getPriority() != AppointmentPriority.EMERGENCY)
                        .thenComparing(Appointment::getTokenNumber))
                .map(mapper::toResponse).toList();
    }

    /** Template variables (SMS/e-mail use date/time/doctorName; push templates use only appointmentDate/Time). */
    private Map<String, Object> notificationVariables(Appointment a, boolean withDoctor) {
        Map<String, Object> v = new java.util.LinkedHashMap<>();
        v.put("appointmentNumber", a.getAppointmentNumber());
        // The doctor and the patient's name are always sent: the in-app message names them, so a parent with a child on
        // the same account can tell whose appointment it is (local QA 5 Dec 2026). Never clinical details.
        if (a.getDoctorName() != null) v.put("doctorName", a.getDoctorName());
        if (a.getPatientName() != null) v.put("patientName", a.getPatientName());
        v.put("date", a.getAppointmentDate().toString());
        v.put("time", a.getStartTime().toString());
        v.put("appointmentDate", a.getAppointmentDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")));
        v.put("appointmentTime", a.getStartTime().format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")));
        // Where to go (optional template sections: left out when unknown).
        if (hospitalInfo != null) {
            hospitalInfo.of(a.getHospitalId()).ifPresent(h -> {
                if (h.name() != null) v.put("hospitalName", h.name());
                if (h.address() != null) v.put("hospitalAddress", h.address());
            });
        }
        if (a.getLocationLabel() != null && !a.getLocationLabel().isBlank()) v.put("location", a.getLocationLabel());
        if ("PAID".equals(a.getPaymentStatus()) && a.getPaymentReference() != null) {
            v.put("paymentNote", "Paid online (ref " + a.getPaymentReference() + ")");
        }
        if (a.getRescheduledFromId() != null) v.put("changeNote", "Rescheduled");
        return v;
    }

    /** Routing for notification-service: the patient's app accounts, the reminder schedule and the in-app link. */
    private Map<String, Object> notificationMetadata(Appointment a) {
        return notificationMetadata(a, null);
    }

    /** {@code rescheduledFrom}: the replaced appointment, whose pending reminders notification-service cancels. */
    private Map<String, Object> notificationMetadata(Appointment a, UUID rescheduledFrom) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("patientId", a.getPatientId().toString());
        m.put("appointmentAt", a.getAppointmentDate().atTime(a.getStartTime()).atZone(hospitalZone).toInstant().toString());
        m.put("deepLink", "moms://appointments/" + a.getId());
        if (rescheduledFrom != null) m.put("rescheduledFrom", rescheduledFrom.toString());
        return m;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    @Transactional
    public AppointmentResponse checkIn(UUID id) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "check in", AppointmentStatus.BOOKED);
        if (!a.getAppointmentDate().equals(LocalDate.now(clock))) {
            throw new BusinessRuleException("CHECK_IN_NOT_TODAY", "Patients can only be checked in on the day of the appointment.");
        }
        // Serialize token assignment per doctor/day through the schedule row lock.
        schedules.lockById(a.getSchedule().getId(), scope.tenantId(), scope.hospitalId());
        a.setTokenNumber(appointments.maxToken(scope.tenantId(), scope.hospitalId(), a.getDoctorId(), a.getAppointmentDate()) + 1);
        a.setStatus(AppointmentStatus.CHECKED_IN);
        a.setCheckedInAt(Instant.now());
        postConsultationCharge(scope, a);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_CHECKED_IN",
                "Appointment", id, a.getPatientId(), "Token " + a.getTokenNumber());
        log.info("Patient checked in appointmentId={} token={}", id, a.getTokenNumber());
        // The doctor's MOMS Staff app and portal: a patient is waiting (no patient details in the alert).
        notifications.toStaff(scope.tenantId(), scope.hospitalId(), "STAFF_WORKLIST_ITEM", "appointment-checked-in:" + id,
                List.of(a.getDoctorId()), null, "momsstaff://opd", "Appointment", id);
        return mapper.toResponse(a);
    }

    private void postConsultationCharge(Scope scope, Appointment a) {
        if (a.isChargePosted() || a.getConsultationServiceId() == null || a.getConsultationFee() == null) {
            return;
        }
        CurrentActor actor = scope.actor();
        charges.post(new ChargeRequest(ChargePublisher.key("APPOINTMENT", a.getId()), scope.tenantId(), scope.hospitalId(),
                a.getPatientId(), a.getPatientName(), a.getPatientUhid(), a.getEncounterId(), null, "appointment-service",
                "APPOINTMENT", a.getId(), a.getConsultationServiceId(), null,
                "Consultation - " + a.getDoctorName(), "CONSULTATION", BigDecimal.ONE, a.getConsultationFee(),
                BigDecimal.ZERO, null, true, a.getDepartmentId(), a.getDoctorId(), Instant.now()));
        a.setChargePosted(true);
        log.info("Consultation charge queued appointmentId={} actor={}", a.getId(), actor.userId());
    }

    @Override
    @Transactional
    public AppointmentResponse startConsultation(UUID id) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "start the consultation for", AppointmentStatus.CHECKED_IN);
        assertTreatingDoctor(scope.actor(), a);
        a.setStatus(AppointmentStatus.IN_CONSULTATION);
        a.setConsultationStartedAt(Instant.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "CONSULTATION_STARTED",
                "Appointment", id, a.getPatientId(), null);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public AppointmentResponse complete(UUID id) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "complete", AppointmentStatus.IN_CONSULTATION);
        assertTreatingDoctor(scope.actor(), a);
        a.setStatus(AppointmentStatus.COMPLETED);
        a.setCompletedAt(Instant.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_COMPLETED",
                "Appointment", id, a.getPatientId(), null);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public AppointmentResponse cancel(UUID id, CancelAppointmentRequest request) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "cancel", AppointmentStatus.PENDING_PAYMENT, AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN);
        boolean wasConfirmed = a.getStatus() != AppointmentStatus.PENDING_PAYMENT;
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setCancelledAt(Instant.now());
        a.setCancellationReason(request.reason());
        a.setHoldExpiresAt(null);
        if ("PAID".equals(a.getPaymentStatus())) {
            // Refunded by OnlinePaymentJob (idempotent, retried until billing confirms).
            a.setPaymentStatus("REFUND_PENDING");
        } else if ("PENDING".equals(a.getPaymentStatus())) {
            a.setPaymentStatus(null);
        }
        if (a.isChargePosted()) {
            charges.cancel(scope.tenantId(), scope.hospitalId(), "APPOINTMENT", a.getId(), "Appointment cancelled");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_CANCELLED",
                "Appointment", id, a.getPatientId(), null);
        if (!wasConfirmed) {
            log.info("Payment hold released id={}", id);
            return mapper.toResponse(a);
        }
        // The cancellation templates show the reason (local QA 5 Dec 2026: without it notification-service refused the whole
        // message, so the patient was never told and the appointment's reminders were never withdrawn).
        Map<String, Object> cancelVars = notificationVariables(a, false);
        if (request.reason() != null && !request.reason().isBlank()) cancelVars.put("reason", request.reason().trim());
        notifications.send(scope.tenantId(), scope.hospitalId(), "APPOINTMENT_CANCELLED", "appointment-cancelled:" + a.getId(),
                a.getPatientMobile(), null, cancelVars, notificationMetadata(a), "Appointment", a.getId());
        log.info("Appointment cancelled id={}", id);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public AppointmentResponse markNoShow(UUID id) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "mark as no-show", AppointmentStatus.BOOKED);
        LocalDate today = LocalDate.now(clock);
        boolean slotOver = a.getAppointmentDate().isBefore(today)
                || (a.getAppointmentDate().equals(today) && !LocalTime.now(clock).isBefore(a.getEndTime()));
        if (!slotOver) {
            throw new BusinessRuleException("NO_SHOW_TOO_EARLY", "A patient can be marked as no-show only after the slot has ended.");
        }
        a.setStatus(AppointmentStatus.NO_SHOW);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_NO_SHOW",
                "Appointment", id, a.getPatientId(), null);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public AppointmentResponse reschedule(UUID id, RescheduleAppointmentRequest request) {
        Scope scope = scopes.hospitalScope();
        Appointment old = find(scope, id);
        requireStatus(old, "reschedule", AppointmentStatus.BOOKED);
        // Free the old position first so the patient-overlap check does not collide with itself.
        old.setStatus(AppointmentStatus.RESCHEDULED);
        appointments.flush();
        Appointment fresh = reserve(scope, request.scheduleId(), request.appointmentDate(), request.startTime(),
                old.getPatientId(), old.getBookingSource());
        fresh.setPatientId(old.getPatientId());
        fresh.setPatientName(old.getPatientName());
        fresh.setPatientUhid(old.getPatientUhid());
        fresh.setPatientMrn(old.getPatientMrn());
        fresh.setPatientMobile(old.getPatientMobile());
        fresh.setVisitType(old.getVisitType());
        fresh.setBookingSource(old.getBookingSource());
        fresh.setPriority(old.getPriority());
        fresh.setReasonForVisit(old.getReasonForVisit());
        fresh.setConsultationServiceId(old.getConsultationServiceId());
        fresh.setConsultationFee(old.getConsultationFee());
        fresh.setPaymentStatus(old.getPaymentStatus());
        fresh.setPaymentIntentId(old.getPaymentIntentId());
        fresh.setPaymentReference(old.getPaymentReference());
        fresh.setBookedByUserId(old.getBookedByUserId());
        fresh.setRescheduledFromId(old.getId());
        fresh.setAppointmentNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "APT"));
        appointments.save(fresh);
        old.setRescheduledToId(fresh.getId());
        old.setCancellationReason("Rescheduled: " + request.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_RESCHEDULED",
                "Appointment", old.getId(), old.getPatientId(), "New appointment " + fresh.getAppointmentNumber());
        notifications.send(scope.tenantId(), scope.hospitalId(), "APPOINTMENT_CONFIRMED", "appointment-booked:" + fresh.getId(),
                fresh.getPatientMobile(), null, notificationVariables(fresh, true), notificationMetadata(fresh, old.getId()), "Appointment", fresh.getId());
        log.info("Appointment rescheduled from={} to={}", old.getId(), fresh.getId());
        return mapper.toResponse(fresh);
    }

    // ------------------------------------------------------------------ events from treatment-service

    @Override
    @Transactional
    public int patientDetailsChanged(com.tattvamedha.moms.appointment.dto.AppointmentDtos.PatientDetailsChangedEvent event) {
        Scope scope = scopes.hospitalScope();
        int changed = 0;
        String mobile = event.mobile() == null || event.mobile().isBlank() ? null : event.mobile();
        for (Appointment a : appointments.findByTenantIdAndPatientId(scope.tenantId(), event.patientId())) {
            boolean differs = !java.util.Objects.equals(a.getPatientName(), event.fullName())
                    || (event.uhid() != null && !event.uhid().equals(a.getPatientUhid()))
                    || !java.util.Objects.equals(a.getPatientMobile(), mobile);
            if (differs) {
                a.setPatientName(event.fullName());
                if (event.uhid() != null) a.setPatientUhid(event.uhid());
                a.setPatientMobile(mobile);
                changed++;
            }
        }
        log.info("Patient details refreshed on appointments patientId={} changed={}", event.patientId(), changed);
        return changed;
    }

    @Override
    @Transactional
    public void encounterStarted(EncounterLinkEvent event, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "appointment.encounter-started")) {
            return;
        }
        Appointment a = find(scope, event.appointmentId());
        a.setEncounterId(event.encounterId());
        if (a.getStatus() == AppointmentStatus.BOOKED || a.getStatus() == AppointmentStatus.CHECKED_IN) {
            if (a.getCheckedInAt() == null) {
                a.setCheckedInAt(Instant.now());
            }
            a.setStatus(AppointmentStatus.IN_CONSULTATION);
            a.setConsultationStartedAt(Instant.now());
            postConsultationCharge(scope, a);
        }
        log.info("Encounter linked to appointment appointmentId={} encounterId={}", a.getId(), event.encounterId());
    }

    @Override
    @Transactional
    public void encounterCompleted(EncounterLinkEvent event, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (!idempotency.firstTime(idempotencyKey, "appointment.encounter-completed")) {
            return;
        }
        Appointment a = find(scope, event.appointmentId());
        if (a.getStatus() == AppointmentStatus.IN_CONSULTATION || a.getStatus() == AppointmentStatus.CHECKED_IN) {
            a.setStatus(AppointmentStatus.COMPLETED);
            a.setCompletedAt(Instant.now());
        }
    }

    // ------------------------------------------------------------------ online payment

    @Override
    @Transactional
    public AppointmentResponse paymentStarted(UUID id, UUID intentId) {
        Scope scope = scopes.hospitalScope();
        Appointment a = find(scope, id);
        requireStatus(a, "pay for", AppointmentStatus.PENDING_PAYMENT);
        a.setPaymentIntentId(intentId);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public AppointmentResponse paymentSucceeded(UUID appointmentId, UUID intentId, String reference) {
        Appointment a = appointments.lockById(appointmentId).orElseThrow(() -> new ResourceNotFoundException("Appointment"));
        if ("PAID".equals(a.getPaymentStatus()) && java.util.Objects.equals(a.getPaymentIntentId(), intentId)) {
            return mapper.toResponse(a); // already confirmed (idempotent)
        }
        if (a.getStatus() != AppointmentStatus.PENDING_PAYMENT) {
            throw new InvalidStateTransitionException("This booking is no longer waiting for payment.");
        }
        a.setStatus(AppointmentStatus.BOOKED);
        a.setHoldExpiresAt(null);
        a.setPaymentStatus("PAID");
        a.setPaymentIntentId(intentId);
        a.setPaymentReference(reference);
        audit.record(a.getTenantId(), a.getHospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_BOOKED",
                "Appointment", a.getId(), a.getPatientId(), a.getAppointmentNumber() + " (paid online " + reference + ")");
        Map<String, Object> vars = notificationVariables(a, true);
        notifications.send(a.getTenantId(), a.getHospitalId(), "APPOINTMENT_CONFIRMED", "appointment-booked:" + a.getId(),
                a.getPatientMobile(), null, vars, notificationMetadata(a), "Appointment", a.getId());
        log.info("Appointment paid and confirmed id={} intentId={}", a.getId(), intentId);
        return mapper.toResponse(a);
    }

    @Override
    @Transactional
    public boolean expireHold(UUID appointmentId) {
        Appointment a = appointments.lockById(appointmentId).orElse(null);
        if (a == null || a.getStatus() != AppointmentStatus.PENDING_PAYMENT || a.getHoldExpiresAt() == null
                || a.getHoldExpiresAt().isAfter(Instant.now(clock))) {
            return false;
        }
        a.setStatus(AppointmentStatus.CANCELLED);
        a.setCancelledAt(Instant.now(clock));
        a.setCancellationReason("Online payment was not completed in time");
        a.setHoldExpiresAt(null);
        a.setPaymentStatus(null);
        audit.record(a.getTenantId(), a.getHospitalId(), AuditCategory.CLINICAL_ACTION, "APPOINTMENT_HOLD_EXPIRED",
                "Appointment", a.getId(), a.getPatientId(), a.getAppointmentNumber());
        log.info("Payment hold expired id={}", a.getId());
        return true;
    }

    @Override
    @Transactional
    public void refundRecorded(UUID appointmentId, String reference) {
        appointments.lockById(appointmentId).ifPresent(a -> {
            if (!"REFUND_PENDING".equals(a.getPaymentStatus())) return;
            a.setPaymentStatus("REFUNDED");
            audit.record(a.getTenantId(), a.getHospitalId(), AuditCategory.DATA_CHANGE, "APPOINTMENT_PAYMENT_REFUNDED",
                    "Appointment", a.getId(), a.getPatientId(), reference);
        });
    }

    // ------------------------------------------------------------------ helpers

    private Appointment find(Scope scope, UUID id) {
        return appointments.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Appointment"));
    }

    private static void requireStatus(Appointment a, String action, AppointmentStatus... allowed) {
        for (AppointmentStatus s : allowed) {
            if (a.getStatus() == s) {
                return;
            }
        }
        throw new InvalidStateTransitionException("Cannot " + action + " an appointment that is "
                + a.getStatus().name().toLowerCase().replace('_', ' ') + ".");
    }

    private static void assertTreatingDoctor(CurrentActor actor, Appointment a) {
        if (actor.staffId() != null && actor.staffId().equals(a.getDoctorId())) {
            return;
        }
        if (actor.has("appointment.manage") || actor.serviceAccount()) {
            return;
        }
        throw new ScopeViolationException("NOT_TREATING_DOCTOR", "Only the assigned doctor can perform this action.");
    }

    private static boolean appliesOn(DoctorSchedule s, LocalDate date) {
        return s.getDayOfWeek().name().equals(date.getDayOfWeek().name())
                && !date.isBefore(s.getValidFrom())
                && (s.getValidTo() == null || !date.isAfter(s.getValidTo()));
    }

    private static boolean blocked(List<ScheduleException> blocks, LocalTime start, LocalTime end) {
        return blocks.stream().anyMatch(b -> b.isFullDay()
                || (b.getStartTime().isBefore(end) && start.isBefore(b.getEndTime())));
    }
}
