package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="staff_emergency_contacts")
public class StaffEmergencyContact extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="contact_name",nullable=false,length=180) private String contactName;
    @Column(nullable=false,length=80) private String relationship;
    @Column(nullable=false,length=30) private String mobile;
    @Column(name="alternate_mobile",length=30) private String alternateMobile;
    @Column(name="primary_contact",nullable=false) private boolean primaryContact;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public String getContactName(){return contactName;} public void setContactName(String v){contactName=v;}
    public String getRelationship(){return relationship;} public void setRelationship(String v){relationship=v;}
    public String getMobile(){return mobile;} public void setMobile(String v){mobile=v;}
    public String getAlternateMobile(){return alternateMobile;} public void setAlternateMobile(String v){alternateMobile=v;}
    public boolean isPrimaryContact(){return primaryContact;} public void setPrimaryContact(boolean v){primaryContact=v;}
}
