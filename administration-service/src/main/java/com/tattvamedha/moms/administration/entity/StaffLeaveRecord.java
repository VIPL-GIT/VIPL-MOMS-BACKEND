package com.tattvamedha.moms.administration.entity;
import com.tattvamedha.moms.administration.entity.enums.LeaveStatus;
import com.tattvamedha.moms.administration.entity.enums.LeaveType;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
@Entity @Table(name="staff_leave_records")
public class StaffLeaveRecord extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Enumerated(EnumType.STRING) @Column(name="leave_type",nullable=false,length=40) private LeaveType leaveType;
    @Column(name="from_date",nullable=false) private LocalDate fromDate;
    @Column(name="to_date",nullable=false) private LocalDate toDate;
    @Column(nullable=false,length=1000) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private LeaveStatus status=LeaveStatus.REQUESTED;
    @Column(name="approver_staff_id") private UUID approverStaffId;
    @Column(name="approver_display_name",length=220) private String approverDisplayName;
    @Column(name="decision_at") private Instant decisionAt;
    @Column(name="decision_notes",length=500) private String decisionNotes;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public LeaveType getLeaveType(){return leaveType;} public void setLeaveType(LeaveType v){leaveType=v;}
    public LocalDate getFromDate(){return fromDate;} public void setFromDate(LocalDate v){fromDate=v;}
    public LocalDate getToDate(){return toDate;} public void setToDate(LocalDate v){toDate=v;}
    public String getReason(){return reason;} public void setReason(String v){reason=v;}
    public LeaveStatus getStatus(){return status;} public void setStatus(LeaveStatus v){status=v;}
    public UUID getApproverStaffId(){return approverStaffId;} public void setApproverStaffId(UUID v){approverStaffId=v;}
    public String getApproverDisplayName(){return approverDisplayName;} public void setApproverDisplayName(String v){approverDisplayName=v;}
    public Instant getDecisionAt(){return decisionAt;} public void setDecisionAt(Instant v){decisionAt=v;}
    public String getDecisionNotes(){return decisionNotes;} public void setDecisionNotes(String v){decisionNotes=v;}
}
