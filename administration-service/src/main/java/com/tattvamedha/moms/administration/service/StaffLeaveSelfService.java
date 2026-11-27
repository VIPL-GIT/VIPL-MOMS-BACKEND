package com.tattvamedha.moms.administration.service;

import com.tattvamedha.moms.administration.dto.request.LeaveRequest;
import com.tattvamedha.moms.administration.dto.response.LeaveResponse;
import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffLeaveRecord;
import com.tattvamedha.moms.administration.entity.enums.LeaveStatus;
import com.tattvamedha.moms.administration.exception.ConflictException;
import com.tattvamedha.moms.administration.exception.InvalidRequestException;
import com.tattvamedha.moms.administration.exception.ResourceNotFoundException;
import com.tattvamedha.moms.administration.mapper.StaffMapper;
import com.tattvamedha.moms.administration.notification.LeaveEvents;
import com.tattvamedha.moms.administration.repository.StaffLeaveRecordRepository;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import com.tattvamedha.moms.administration.security.CurrentActor;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leave requests made by staff members themselves (MOMS Staff "Apply for leave" / "Withdraw"). */
@Service
public class StaffLeaveSelfService {

    private static final Logger log = LoggerFactory.getLogger(StaffLeaveSelfService.class);
    private static final int MAX_DAYS = 180;

    private final StaffRepository staff;
    private final StaffLeaveRecordRepository leaves;
    private final StaffAuditService audit;
    private final StaffMapper mapper;
    private final LeaveEvents events;
    private final JdbcTemplate jdbc;

    public StaffLeaveSelfService(StaffRepository staff, StaffLeaveRecordRepository leaves, StaffAuditService audit,
                                 StaffMapper mapper, LeaveEvents events, JdbcTemplate jdbc) {
        this.staff = staff;
        this.leaves = leaves;
        this.audit = audit;
        this.mapper = mapper;
        this.events = events;
        this.jdbc = jdbc;
    }

    @Transactional
    public LeaveResponse request(CurrentActor actor, LeaveRequest r) {
        Staff me = mine(actor);
        if (r.toDate().isBefore(r.fromDate())) {
            throw new InvalidRequestException("The leave end date cannot be before the start date.");
        }
        if (r.fromDate().isBefore(LocalDate.now())) {
            throw new InvalidRequestException("Leave cannot start in the past. Ask your administrator to record past leave.");
        }
        if (r.fromDate().plusDays(MAX_DAYS).isBefore(r.toDate())) {
            throw new InvalidRequestException("A single leave request can cover at most " + MAX_DAYS + " days.");
        }
        Integer overlapping = jdbc.queryForObject("""
                SELECT COUNT(*) FROM staff_leave_records WHERE staff_id = ? AND status IN ('REQUESTED', 'APPROVED')
                  AND from_date <= ? AND to_date >= ?""", Integer.class, me.getId(), r.toDate(), r.fromDate());
        if (overlapping != null && overlapping > 0) {
            throw new ConflictException("You already have a leave request for some of these dates.");
        }
        StaffLeaveRecord l = new StaffLeaveRecord();
        l.setStaffId(me.getId());
        l.setLeaveType(r.leaveType());
        l.setFromDate(r.fromDate());
        l.setToDate(r.toDate());
        l.setReason(r.reason().trim());
        l.setStatus(LeaveStatus.REQUESTED);
        l.setCreatedBy(actor.userId());
        l = leaves.save(l);
        audit.record(me, actor.userId(), "LEAVE_REQUESTED", "StaffLeaveRecord", l.getId(),
                r.leaveType() + " " + r.fromDate() + " to " + r.toDate());
        events.submitted(me, l);
        log.info("Leave requested by staff staffId={} leaveId={}", me.getId(), l.getId());
        return mapper.leave(l);
    }

    @Transactional
    public LeaveResponse withdraw(CurrentActor actor, UUID leaveId) {
        Staff me = mine(actor);
        StaffLeaveRecord l = leaves.findByIdAndStaffId(leaveId, me.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        if (l.getStatus() == LeaveStatus.CANCELLED || l.getStatus() == LeaveStatus.REJECTED) {
            throw new ConflictException("This leave request is already closed.");
        }
        if (l.getStatus() == LeaveStatus.APPROVED && !l.getFromDate().isAfter(LocalDate.now())) {
            throw new ConflictException("Leave that has already started cannot be withdrawn. Ask your administrator.");
        }
        l.setStatus(LeaveStatus.CANCELLED);
        l.setUpdatedBy(actor.userId());
        l = leaves.save(l);
        audit.record(me, actor.userId(), "LEAVE_WITHDRAWN", "StaffLeaveRecord", l.getId(), "Withdrawn by the staff member");
        events.withdrawn(me, l);
        log.info("Leave withdrawn by staff staffId={} leaveId={}", me.getId(), l.getId());
        return mapper.leave(l);
    }

    private Staff mine(CurrentActor actor) {
        if (actor.staffId() == null) {
            throw new ResourceNotFoundException("No staff profile is linked to this sign-in");
        }
        Staff me = staff.findById(actor.staffId()).filter(s -> !s.isDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("No staff profile is linked to this sign-in"));
        if (actor.organizationId() != null && !actor.organizationId().equals(me.getTenantId())) {
            throw new ResourceNotFoundException("No staff profile is linked to this sign-in");
        }
        return me;
    }
}
