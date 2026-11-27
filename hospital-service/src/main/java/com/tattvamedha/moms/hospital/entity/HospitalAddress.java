package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity @Table(name="hospital_addresses")
public class HospitalAddress extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Column(name="address_line1",nullable=false,length=250) private String addressLine1;
 @Column(name="address_line2",length=250) private String addressLine2;
 @Column(nullable=false,length=100) private String city;@Column(length=100) private String district;
 @Column(nullable=false,length=100) private String state;@Column(nullable=false,length=100) private String country;
 @Column(name="postal_code",nullable=false,length=20) private String postalCode;
 @Column(name="latitude") private Double latitude;@Column(name="longitude") private Double longitude;
 @Column(nullable=false) private boolean primaryAddress=true;@Column(nullable=false) private boolean active=true;
}