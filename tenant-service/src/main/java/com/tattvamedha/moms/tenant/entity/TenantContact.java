package com.tattvamedha.moms.tenant.entity;
import com.tattvamedha.moms.tenant.entity.enums.ContactType;
import jakarta.persistence.*;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity @Table(name="tenant_contacts")
public class TenantContact extends BaseEntity {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Enumerated(EnumType.STRING) @Column(name="contact_type", nullable=false, length=30)
    private ContactType contactType;
    @Column(name="contact_name", nullable=false, length=150) private String contactName;
    @Column(name="designation", length=120) private String designation;
    @Column(length=200) private String email;
    @Column(length=30) private String mobile;
    @Column(name="alternate_mobile", length=30) private String alternateMobile;
    @Column(nullable=false) private boolean primaryContact;
    @Column(nullable=false) private boolean active = true;
}
