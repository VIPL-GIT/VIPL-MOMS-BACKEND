package com.tattvamedha.moms.tenant.entity;
import com.tattvamedha.moms.tenant.entity.enums.AddressType;
import jakarta.persistence.*;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity @Table(name="tenant_addresses")
public class TenantAddress extends BaseEntity {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Enumerated(EnumType.STRING) @Column(name="address_type", nullable=false, length=30)
    private AddressType addressType;
    @Column(name="address_line1", nullable=false, length=250) private String addressLine1;
    @Column(name="address_line2", length=250) private String addressLine2;
    @Column(nullable=false, length=100) private String city;
    @Column(length=100) private String district;
    @Column(nullable=false, length=100) private String state;
    @Column(nullable=false, length=100) private String country;
    @Column(name="postal_code", nullable=false, length=20) private String postalCode;
    @Column(nullable=false) private boolean primaryAddress;
    @Column(nullable=false) private boolean active = true;
}
