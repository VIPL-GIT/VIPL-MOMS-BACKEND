package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import java.time.LocalDate;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_licenses",uniqueConstraints=@UniqueConstraint(name="uk_hospital_license",columnNames={"hospital_id","license_type","license_number"}))
public class HospitalLicense extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Column(name="license_type",nullable=false,length=100) private String licenseType;
 @Column(name="license_number",nullable=false,length=150) private String licenseNumber;
 @Column(name="issuing_authority",nullable=false,length=200) private String issuingAuthority;
 @Column(name="issued_on") private LocalDate issuedOn;@Column(name="valid_until") private LocalDate validUntil;
 @Column(name="document_url",length=1000) private String documentUrl;@Column(nullable=false) private boolean verified;
 @Column(nullable=false) private boolean active=true;
}