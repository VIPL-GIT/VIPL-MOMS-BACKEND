package com.tattvamedha.moms.administration.controller;

import com.tattvamedha.moms.administration.exception.ForbiddenOperationException;
import com.tattvamedha.moms.administration.exception.ResourceNotFoundException;
import com.tattvamedha.moms.administration.security.CurrentActor;
import com.tattvamedha.moms.administration.security.JwtActorResolver;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read endpoints for the MOMS Staff app.
 *
 * <ul>
 *   <li>{@code /staff/me/shifts}, {@code /staff/me/leaves}: any signed-in staff member sees their own roster and leave
 *       requests (the per-staff endpoints need administration permissions most clinical staff do not have).</li>
 *   <li>{@code /leave-requests}: leave requests of one hospital awaiting a decision, for administrators. Decisions
 *       still go through {@code PATCH /staff/{id}/leaves/{leaveId}/status}.</li>
 * </ul>
 */
@RestController
public class StaffWorkController {

    private final JdbcTemplate jdbc;
    private final JwtActorResolver actors;
    private final com.tattvamedha.moms.administration.service.StaffLeaveSelfService selfLeave;

    public StaffWorkController(JdbcTemplate jdbc, JwtActorResolver actors,
                               com.tattvamedha.moms.administration.service.StaffLeaveSelfService selfLeave) {
        this.jdbc = jdbc;
        this.actors = actors;
        this.selfLeave = selfLeave;
    }

    @GetMapping("/api/v1/administration/staff/me/shifts")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> myShifts(Authentication a) {
        UUID staffId = requireStaff(actors.resolve(a));
        return jdbc.query("""
                SELECT id, hospital_name, department_name, shift_name, day_of_week, start_time, end_time, effective_from, effective_to
                FROM staff_shift_assignments
                WHERE staff_id = ? AND active AND (effective_to IS NULL OR effective_to >= current_date)
                ORDER BY CASE day_of_week WHEN 'MONDAY' THEN 1 WHEN 'TUESDAY' THEN 2 WHEN 'WEDNESDAY' THEN 3 WHEN 'THURSDAY' THEN 4
                         WHEN 'FRIDAY' THEN 5 WHEN 'SATURDAY' THEN 6 ELSE 7 END, start_time
                LIMIT 200""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("hospitalName", rs.getString(2));
                    m.put("departmentName", rs.getString(3));
                    m.put("shiftName", rs.getString(4));
                    m.put("dayOfWeek", rs.getString(5));
                    m.put("startTime", rs.getString(6));
                    m.put("endTime", rs.getString(7));
                    m.put("effectiveFrom", rs.getString(8));
                    m.put("effectiveTo", rs.getString(9));
                    return m;
                }, staffId);
    }

    @GetMapping("/api/v1/administration/staff/me/leaves")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public Map<String, Object> myLeaves(Authentication a, @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        UUID staffId = requireStaff(actors.resolve(a));
        return page("""
                SELECT l.id, l.staff_id, s.display_name, l.leave_type, l.from_date, l.to_date, l.reason, l.status,
                       l.approver_display_name, l.decision_at, l.decision_notes
                FROM staff_leave_records l JOIN staff s ON s.id = l.staff_id
                WHERE l.staff_id = ?""", List.of(staffId), "l.from_date DESC, l.id", page, size);
    }

    /** A staff member applies for leave; approvers at their hospital are notified. */
    @org.springframework.web.bind.annotation.PostMapping("/api/v1/administration/staff/me/leaves")
    @PreAuthorize("isAuthenticated()")
    public org.springframework.http.ResponseEntity<com.tattvamedha.moms.administration.dto.response.LeaveResponse> requestLeave(
            Authentication a, @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody
            com.tattvamedha.moms.administration.dto.request.LeaveRequest request) {
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(selfLeave.request(actors.resolve(a), request));
    }

    /** A staff member withdraws their own pending (or not yet started) leave. */
    @org.springframework.web.bind.annotation.PostMapping("/api/v1/administration/staff/me/leaves/{leaveId}/withdraw")
    @PreAuthorize("isAuthenticated()")
    public com.tattvamedha.moms.administration.dto.response.LeaveResponse withdrawLeave(Authentication a,
            @org.springframework.web.bind.annotation.PathVariable UUID leaveId) {
        return selfLeave.withdraw(actors.resolve(a), leaveId);
    }

    @GetMapping("/api/v1/administration/leave-requests")
    @PreAuthorize("hasAuthority('administration.staff.leave.approve')")
    @Transactional(readOnly = true)
    public Map<String, Object> leaveRequests(Authentication a, @RequestParam(required = false) UUID hospitalId,
                                             @org.springframework.web.bind.annotation.RequestHeader(value = "X-Hospital-Id", required = false) UUID workingHospitalId,
                                             @RequestParam(defaultValue = "REQUESTED") String status,
                                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        CurrentActor actor = actors.resolve(a);
        // Organisation-level users choose a working hospital in the portal; it arrives as X-Hospital-Id.
        UUID hospital = hospitalId != null ? hospitalId : actor.hospitalId() != null ? actor.hospitalId() : workingHospitalId;
        if (hospital == null) {
            throw new com.tattvamedha.moms.administration.exception.InvalidRequestException(
                    "Choose a hospital to see its leave requests.");
        }
        if (!actor.primeSuperAdmin() && actor.hospitalId() != null && !actor.hospitalId().equals(hospital)) {
            throw new ForbiddenOperationException("You can only review leave requests of your own hospital");
        }
        if (!List.of("REQUESTED", "APPROVED", "REJECTED", "CANCELLED").contains(status)) {
            status = "REQUESTED";
        }
        List<Object> params = new ArrayList<>(List.of(status, hospital, hospital));
        String tenantFilter = "";
        if (!actor.primeSuperAdmin()) {
            tenantFilter = " AND s.tenant_id = ?";
            params.add(actor.organizationId());
        }
        return page("""
                SELECT l.id, l.staff_id, s.display_name, l.leave_type, l.from_date, l.to_date, l.reason, l.status,
                       l.approver_display_name, l.decision_at, l.decision_notes
                FROM staff_leave_records l JOIN staff s ON s.id = l.staff_id
                WHERE l.status = ?
                  AND (s.primary_hospital_id = ? OR EXISTS (SELECT 1 FROM staff_hospital_assignments h
                       WHERE h.staff_id = s.id AND h.hospital_id = ? AND h.active))""" + tenantFilter,
                params, "l.from_date, l.id", page, size);
    }

    private static UUID requireStaff(CurrentActor actor) {
        if (actor.staffId() == null) {
            throw new ResourceNotFoundException("No staff profile is linked to this sign-in");
        }
        return actor.staffId();
    }

    private Map<String, Object> page(String select, List<Object> params, String orderBy, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        List<Object> all = new ArrayList<>(params);
        all.add(safeSize + 1);
        all.add((long) safePage * safeSize);
        List<Map<String, Object>> rows = jdbc.query(select + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("staffId", rs.getObject(2, UUID.class));
                    m.put("staffName", rs.getString(3));
                    m.put("leaveType", rs.getString(4));
                    m.put("fromDate", rs.getString(5));
                    m.put("toDate", rs.getString(6));
                    m.put("reason", rs.getString(7));
                    m.put("status", rs.getString(8));
                    m.put("approverName", rs.getString(9));
                    Timestamp at = rs.getTimestamp(10);
                    m.put("decisionAt", at == null ? null : at.toInstant());
                    m.put("decisionNotes", rs.getString(11));
                    return m;
                }, all.toArray());
        boolean hasNext = rows.size() > safeSize;
        // Total for pagers and dashboard counts: counted by PostgreSQL, stopped at 10,001 like other MOMS lists.
        long total;
        if (!hasNext) {
            total = (long) safePage * safeSize + rows.size();
        } else {
            Long n = jdbc.queryForObject("SELECT count(*) FROM (" + select + " LIMIT 10001) c", Long.class, params.toArray());
            total = n == null ? 0 : n;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", hasNext ? rows.subList(0, safeSize) : rows);
        body.put("page", safePage);
        body.put("size", safeSize);
        body.put("totalElements", total);
        body.put("totalPages", (int) Math.ceil((double) total / safeSize));
        body.put("totalCapped", total > 10000);
        body.put("hasNext", hasNext);
        body.put("hasPrevious", safePage > 0);
        return body;
    }
}
