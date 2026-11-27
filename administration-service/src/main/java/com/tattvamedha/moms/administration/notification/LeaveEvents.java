package com.tattvamedha.moms.administration.notification;

import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffLeaveRecord;
import com.tattvamedha.moms.administration.entity.enums.LeaveStatus;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Leave workflow events for MOMS Staff and the portal:
 * <ul>
 *   <li>submitted -> everyone allowed to approve leave at the staff member's hospital;</li>
 *   <li>approved / rejected / cancelled by an approver -> the staff member;</li>
 *   <li>withdrawn by the staff member -> the approvers.</li>
 * </ul>
 */
@Component
public class LeaveEvents {

    public static final String APPROVER_PERMISSION = "administration.staff.leave.approve";

    private final StaffNotificationOutbox outbox;

    public LeaveEvents(StaffNotificationOutbox outbox) {
        this.outbox = outbox;
    }

    public void submitted(Staff staff, StaffLeaveRecord leave) {
        outbox.toStaff(staff.getTenantId(), staff.getPrimaryHospitalId(), "STAFF_APPROVAL_REQUIRED",
                "leave-submitted:" + leave.getId(), null, APPROVER_PERMISSION, "momsstaff://approvals",
                Map.of("fromDate", leave.getFromDate().toString(), "toDate", leave.getToDate().toString()),
                "StaffLeaveRecord", leave.getId());
    }

    public void decided(Staff staff, StaffLeaveRecord leave) {
        LeaveStatus s = leave.getStatus();
        String decision = s == LeaveStatus.APPROVED ? "approved" : s == LeaveStatus.REJECTED ? "rejected" : "cancelled";
        outbox.toStaff(staff.getTenantId(), staff.getPrimaryHospitalId(), "STAFF_LEAVE_DECIDED",
                "leave-decided:" + leave.getId() + ":" + s.name(), List.of(staff.getId()), null, "momsstaff://schedule",
                Map.of("decision", decision, "fromDate", leave.getFromDate().toString(),
                        "toDate", leave.getToDate().toString()),
                "StaffLeaveRecord", leave.getId());
    }

    public void withdrawn(Staff staff, StaffLeaveRecord leave) {
        outbox.toStaff(staff.getTenantId(), staff.getPrimaryHospitalId(), "STAFF_LEAVE_WITHDRAWN",
                "leave-withdrawn:" + leave.getId(), null, APPROVER_PERMISSION, "momsstaff://approvals",
                Map.of("fromDate", leave.getFromDate().toString()), "StaffLeaveRecord", leave.getId());
    }
}
