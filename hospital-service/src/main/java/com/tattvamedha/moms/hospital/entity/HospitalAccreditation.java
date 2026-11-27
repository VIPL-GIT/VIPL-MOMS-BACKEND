package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import java.time.LocalDate;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity @Table(name="hospital_accreditations")
public class HospitalAccreditation extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Column(name="accreditation_body",nullable=false,length=200) private String accreditationBody;
 @Column(name="certificate_number",nullable=false,length=150) private String certificateNumber;
 @Column(name="valid_from") private LocalDate validFrom;@Column(name="valid_until") private LocalDate validUntil;
 @Column(name="document_url",length=1000) private String documentUrl;@Column(nullable=false) private boolean active=true;
}