package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity @Table(name="hospital_contacts")
public class HospitalContact extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Column(name="contact_type",nullable=false,length=40) private String contactType;
 @Column(name="contact_name",nullable=false,length=150) private String contactName;
 @Column(length=120) private String designation;@Column(length=200) private String email;
 @Column(length=30) private String mobile;@Column(name="alternate_mobile",length=30) private String alternateMobile;
 @Column(nullable=false) private boolean primaryContact;@Column(nullable=false) private boolean active=true;
}