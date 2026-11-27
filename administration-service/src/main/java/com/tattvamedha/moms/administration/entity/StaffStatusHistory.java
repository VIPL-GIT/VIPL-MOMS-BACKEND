package com.tattvamedha.moms.administration.entity;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="staff_status_history")
public class StaffStatusHistory extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Enumerated(EnumType.STRING) @Column(name="from_status",length=30) private StaffStatus fromStatus;
    @Enumerated(EnumType.STRING) @Column(name="to_status",nullable=false,length=30) private StaffStatus toStatus;
    @Column(nullable=false,length=500) private String reason;
    @Column(name="changed_by",nullable=false) private UUID changedBy;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public StaffStatus getFromStatus(){return fromStatus;} public void setFromStatus(StaffStatus v){fromStatus=v;}
    public StaffStatus getToStatus(){return toStatus;} public void setToStatus(StaffStatus v){toStatus=v;}
    public String getReason(){return reason;} public void setReason(String v){reason=v;}
    public UUID getChangedBy(){return changedBy;} public void setChangedBy(UUID v){changedBy=v;}
}
