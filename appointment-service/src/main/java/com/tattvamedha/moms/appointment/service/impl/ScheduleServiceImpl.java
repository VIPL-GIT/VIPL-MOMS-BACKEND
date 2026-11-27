package com.tattvamedha.moms.appointment.service.impl;

import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleRequest;
import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleStatusRequest;
import com.tattvamedha.moms.appointment.dto.request.ScheduleExceptionRequest;
import com.tattvamedha.moms.appointment.dto.response.DoctorScheduleResponse;
import com.tattvamedha.moms.appointment.dto.response.ScheduleExceptionResponse;
import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import com.tattvamedha.moms.appointment.entity.ScheduleException;
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.mapper.DoctorScheduleMapper;
import com.tattvamedha.moms.appointment.mapper.ScheduleExceptionMapper;
import com.tattvamedha.moms.appointment.repository.DoctorScheduleRepository;
import com.tattvamedha.moms.appointment.repository.ScheduleExceptionRepository;
import com.tattvamedha.moms.appointment.service.ScheduleService;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleServiceImpl implements ScheduleService {

    private static final List<String> SCHEDULABLE = List.of("DOCTOR", "THERAPIST", "PHYSIOTHERAPIST", "DIETITIAN", "COUNSELLOR");

    private final DoctorScheduleRepository schedules;
    private final ScheduleExceptionRepository exceptions;
    private final DoctorScheduleMapper scheduleMapper;
    private final ScheduleExceptionMapper exceptionMapper;
    private final ReferenceDataClient references;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.InternalServiceClient client;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** A consultation room as the facility register describes it (hospital-service, internal). */
    public record RoomRef(UUID roomId, String roomNumber, String roomName, String roomType, String status, UUID departmentId,
                          Integer maximumOccupancy, boolean shared, String serviceLocationName, String serviceLocationType,
                          String label, boolean active) {
    }

    @Override
    @Transactional
    public DoctorScheduleResponse create(DoctorScheduleRequest request) {
        Scope scope = scopes.hospitalScope();
        validateShape(request);
        var clinician = references.clinician(scope, request.doctorId(), request.departmentId(), SCHEDULABLE);
        RoomRef room = consultationRoom(scope, request.roomId(), request.departmentId());
        lockDoctorAndRoom(scope, request.doctorId(), request.roomId());
        assertNoOverlap(scope, request, null);
        assertRoomFree(scope, request.roomId(), room, request.dayOfWeek(), request.startTime(), request.endTime(),
                request.validFrom(), request.validTo(), request.doctorId(), null);
        references.activeDepartment(scope, request.departmentId());
        DoctorSchedule s = scheduleMapper.toEntity(request);
        applyRoom(s, room);
        s.setTenantId(scope.tenantId());
        s.setHospitalId(scope.hospitalId());
        s.setDoctorId(request.doctorId());
        s.setDoctorName(clinician.displayName());
        s.setStatus(ScheduleStatus.ACTIVE);
        schedules.save(s);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "DOCTOR_SCHEDULE_CREATED",
                "DoctorSchedule", s.getId(), null, s.getDayOfWeek() + " " + s.getStartTime() + "-" + s.getEndTime());
        log.info("Doctor schedule created id={} doctorId={} day={}", s.getId(), s.getDoctorId(), s.getDayOfWeek());
        return scheduleMapper.toResponse(s);
    }

    @Override
    @Transactional
    public DoctorScheduleResponse update(UUID id, DoctorScheduleRequest request) {
        Scope scope = scopes.hospitalScope();
        DoctorSchedule s = find(scope, id);
        if (!s.getDoctorId().equals(request.doctorId())) {
            throw new BusinessRuleException("SCHEDULE_DOCTOR_IMMUTABLE",
                    "A schedule cannot be moved to another doctor. Create a new schedule instead.");
        }
        validateShape(request);
        references.clinician(scope, request.doctorId(), request.departmentId(), SCHEDULABLE);
        // Editing keeps the current room unless another one is chosen.
        UUID roomId = request.roomId() != null ? request.roomId() : s.getRoomId();
        RoomRef room = consultationRoom(scope, roomId, request.departmentId());
        lockDoctorAndRoom(scope, request.doctorId(), roomId);
        assertNoOverlap(scope, request, id);
        if (s.getStatus() == ScheduleStatus.ACTIVE) {
            assertRoomFree(scope, roomId, room, request.dayOfWeek(), request.startTime(), request.endTime(),
                    request.validFrom(), request.validTo(), request.doctorId(), id);
        }
        if (request.departmentId() != null && !request.departmentId().equals(s.getDepartmentId())) {
            references.activeDepartment(scope, request.departmentId());
        }
        scheduleMapper.update(request, s);
        applyRoom(s, room);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "DOCTOR_SCHEDULE_UPDATED",
                "DoctorSchedule", id, null, "Updated");
        return scheduleMapper.toResponse(s);
    }

    @Override
    @Transactional(readOnly = true)
    public DoctorScheduleResponse get(UUID id) {
        return scheduleMapper.toResponse(find(scopes.hospitalScope(), id));
    }

    @Override
    @Transactional
    public DoctorScheduleResponse changeStatus(UUID id, DoctorScheduleStatusRequest request) {
        Scope scope = scopes.hospitalScope();
        DoctorSchedule s = find(scope, id);
        if (request.status() == ScheduleStatus.ACTIVE && s.getStatus() != ScheduleStatus.ACTIVE) {
            // Re-activating takes the room and the doctor's time again: both must still be free.
            lockDoctorAndRoom(scope, s.getDoctorId(), s.getRoomId());
            assertNoOverlap(scope, new DoctorScheduleRequest(s.getDoctorId(), s.getDepartmentId(), s.getDayOfWeek(), s.getStartTime(),
                    s.getEndTime(), s.getSlotMinutes(), s.getMaxPatientsPerSlot(), s.getConsultationServiceId(), s.getValidFrom(),
                    s.getValidTo(), s.getLocation(), s.getRoomId()), id);
            if (s.getRoomId() != null) {
                RoomRef room = consultationRoom(scope, s.getRoomId(), s.getDepartmentId());
                assertRoomFree(scope, s.getRoomId(), room, s.getDayOfWeek(), s.getStartTime(), s.getEndTime(), s.getValidFrom(),
                        s.getValidTo(), s.getDoctorId(), id);
                applyRoom(s, room);
            }
        }
        s.setStatus(request.status());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "DOCTOR_SCHEDULE_STATUS_CHANGED",
                "DoctorSchedule", id, null, request.status().name());
        return scheduleMapper.toResponse(s);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DoctorScheduleResponse> list(UUID doctorId, UUID departmentId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<DoctorSchedule>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("doctorId", doctorId), Specs.eq("departmentId", departmentId));
        return PageResponse.of(schedules.findAll(spec, PageRequests.of(page, size, "doctorName,asc",
                Set.of("doctorName", "dayOfWeek", "startTime", "createdAt"), "doctorName,asc")), scheduleMapper::toResponse);
    }

    @Override
    @Transactional
    public ScheduleExceptionResponse addException(ScheduleExceptionRequest request) {
        Scope scope = scopes.hospitalScope();
        boolean fullDay = request.fullDay() == null || request.fullDay();
        if (!fullDay && (request.startTime() == null || request.endTime() == null || !request.endTime().isAfter(request.startTime()))) {
            throw new BusinessRuleException("INVALID_EXCEPTION_WINDOW", "Provide a valid start and end time for a partial-day exception.");
        }
        if (request.exceptionDate().isBefore(LocalDate.now())) {
            throw new BusinessRuleException("EXCEPTION_IN_PAST", "Exceptions cannot be added for past dates.");
        }
        ScheduleException e = exceptionMapper.toEntity(request);
        e.setTenantId(scope.tenantId());
        e.setHospitalId(scope.hospitalId());
        e.setDoctorId(request.doctorId());
        e.setFullDay(fullDay);
        e.setActive(true);
        exceptions.save(e);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SCHEDULE_EXCEPTION_ADDED",
                "ScheduleException", e.getId(), null, e.getExceptionType() + " " + e.getExceptionDate());
        log.info("Schedule exception added doctorId={} date={} type={}", e.getDoctorId(), e.getExceptionDate(), e.getExceptionType());
        return exceptionMapper.toResponse(e);
    }

    @Override
    @Transactional
    public void cancelException(UUID id) {
        Scope scope = scopes.hospitalScope();
        ScheduleException e = exceptions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Schedule exception"));
        e.setActive(false);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "SCHEDULE_EXCEPTION_CANCELLED",
                "ScheduleException", id, null, "Cancelled");
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<ScheduleExceptionResponse> exceptions(UUID doctorId, LocalDate from, LocalDate to, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<ScheduleException>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                Specs.eq("doctorId", doctorId), Specs.eq("active", true),
                Specs.onOrAfter("exceptionDate", from), Specs.onOrBefore("exceptionDate", to));
        return com.tattvamedha.moms.common.api.PageResponse.of(exceptions.findAll(spec, com.tattvamedha.moms.common.api.PageRequests.bounded(page, size, org.springframework.data.domain.Sort.by("exceptionDate").ascending())),
                exceptionMapper::toResponse);
    }

    private DoctorSchedule find(Scope scope, UUID id) {
        return schedules.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Doctor schedule"));
    }

    // ------------------------------------------------------------------ consultation rooms

    /**
     * The room must exist in this hospital's facility register, be active and in service, be a consultation room
     * (room type CONSULTATION or mapped to an OPD service location) and belong to the schedule's department or to
     * no department. Null when no room is chosen (older schedules with a free-text location).
     */
    RoomRef consultationRoom(Scope scope, UUID roomId, UUID departmentId) {
        if (roomId == null) {
            return null;
        }
        RoomRef room = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + scope.hospitalId() + "/rooms/" + roomId,
                        null, null, new org.springframework.core.ParameterizedTypeReference<RoomRef>() { })
                .orElseThrow(() -> new BusinessRuleException("ROOM_NOT_IN_HOSPITAL",
                        "The selected consultation room does not belong to this hospital."));
        if (!room.active() || "MAINTENANCE".equals(room.status()) || "INACTIVE".equals(room.status())) {
            throw new BusinessRuleException("ROOM_UNAVAILABLE", "The selected room is unavailable at this time.");
        }
        if (!"CONSULTATION".equals(room.roomType()) && !"OPD".equals(room.serviceLocationType())) {
            throw new BusinessRuleException("ROOM_NOT_FOR_CONSULTATION",
                    "The selected room is not set up as an OPD consultation room. Choose a consultation room.");
        }
        if (departmentId != null && room.departmentId() != null && !departmentId.equals(room.departmentId())) {
            throw new BusinessRuleException("ROOM_OTHER_DEPARTMENT", "The selected room belongs to another department.");
        }
        return room;
    }

    private static void applyRoom(DoctorSchedule s, RoomRef room) {
        if (room == null) {
            return;
        }
        s.setRoomId(room.roomId());
        s.setLocationLabel(room.label());
        s.setRoomCapacity(room.maximumOccupancy() == null || room.maximumOccupancy() < 1 ? 1 : room.maximumOccupancy());
        if (s.getLocation() == null || s.getLocation().isBlank()) {
            String text = "Room " + room.roomNumber() + (room.roomName() == null || room.roomName().isBlank() ? "" : " · " + room.roomName());
            s.setLocation(text.length() > 150 ? text.substring(0, 150) : text);
        }
    }

    /**
     * Serialises schedule changes for the same doctor and the same room (transaction-scoped PostgreSQL advisory
     * locks, taken in a fixed order), so two administrators cannot book the same room or doctor at the same time.
     */
    private void lockDoctorAndRoom(Scope scope, UUID doctorId, UUID roomId) {
        java.util.List<String> keys = new java.util.ArrayList<>();
        keys.add("schedule-doctor:" + scope.hospitalId() + ":" + doctorId);
        if (roomId != null) {
            keys.add("schedule-room:" + scope.hospitalId() + ":" + roomId);
        }
        keys.stream().sorted().forEach(k -> jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", k));
    }

    /** Refuses a schedule that would put more doctors in the room at once than the room allows. */
    private void assertRoomFree(Scope scope, UUID roomId, RoomRef room, com.tattvamedha.moms.appointment.entity.enums.Weekday day,
                                java.time.LocalTime start, java.time.LocalTime end, LocalDate from, LocalDate to, UUID doctorId,
                                UUID excludeId) {
        if (roomId == null) {
            return;
        }
        int capacity = room == null || room.maximumOccupancy() == null || room.maximumOccupancy() < 1 ? 1 : room.maximumOccupancy();
        List<DoctorSchedule> clashes = schedules.findAll(Specs.<DoctorSchedule>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("roomId", roomId), Specs.eq("status", ScheduleStatus.ACTIVE), Specs.eq("dayOfWeek", day))).stream()
                .filter(s -> !s.getId().equals(excludeId))
                .filter(s -> !s.getDoctorId().equals(doctorId))
                .filter(s -> datesOverlap(s.getValidFrom(), s.getValidTo(), from, to))
                .filter(s -> s.getStartTime().isBefore(end) && start.isBefore(s.getEndTime()))
                .toList();
        long otherDoctors = clashes.stream().map(DoctorSchedule::getDoctorId).distinct().count();
        if (otherDoctors >= capacity) {
            DoctorSchedule c = clashes.get(0);
            throw new DuplicateResourceException("ROOM_ALREADY_ASSIGNED",
                    "This consultation room is already assigned during the selected time (" + c.getDoctorName() + ", "
                            + c.getStartTime() + "–" + c.getEndTime() + ").");
        }
    }

    private void validateShape(DoctorScheduleRequest r) {
        if (!r.endTime().isAfter(r.startTime())) {
            throw new BusinessRuleException("INVALID_SCHEDULE_TIME", "End time must be after start time.");
        }
        long minutes = Duration.between(r.startTime(), r.endTime()).toMinutes();
        if (minutes % r.slotMinutes() != 0) {
            throw new BusinessRuleException("INVALID_SLOT_DURATION",
                    "The session length (" + minutes + " min) must be a multiple of the slot duration (" + r.slotMinutes() + " min).");
        }
        if (r.validTo() != null && r.validTo().isBefore(r.validFrom())) {
            throw new BusinessRuleException("INVALID_VALIDITY", "'Valid to' must be on or after 'valid from'.");
        }
    }

    private void assertNoOverlap(Scope scope, DoctorScheduleRequest r, UUID excludeId) {
        boolean overlaps = schedules.findByTenantIdAndHospitalIdAndDoctorIdAndStatus(scope.tenantId(), scope.hospitalId(),
                        r.doctorId(), ScheduleStatus.ACTIVE).stream()
                .filter(s -> !s.getId().equals(excludeId))
                .filter(s -> s.getDayOfWeek() == r.dayOfWeek())
                .filter(s -> datesOverlap(s.getValidFrom(), s.getValidTo(), r.validFrom(), r.validTo()))
                .anyMatch(s -> s.getStartTime().isBefore(r.endTime()) && r.startTime().isBefore(s.getEndTime()));
        if (overlaps) {
            throw new DuplicateResourceException("SCHEDULE_OVERLAP",
                    "This doctor already has an overlapping schedule on " + r.dayOfWeek().name().toLowerCase() + ".");
        }
    }

    private static boolean datesOverlap(LocalDate aFrom, LocalDate aTo, LocalDate bFrom, LocalDate bTo) {
        LocalDate far = LocalDate.of(9999, 12, 31);
        return !aFrom.isAfter(bTo == null ? far : bTo) && !bFrom.isAfter(aTo == null ? far : aTo);
    }
}
