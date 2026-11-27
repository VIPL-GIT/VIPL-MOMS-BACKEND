package com.tattvamedha.moms.tenant.entity;
import jakarta.persistence.*;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity
@Table(name="tenant_branding", uniqueConstraints=@UniqueConstraint(name="uk_tenant_branding", columnNames="tenant_id"))
public class TenantBranding extends BaseEntity {
    @OneToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Column(name="application_name", length=150) private String applicationName;
    @Column(name="logo_url", length=1000) private String logoUrl;
    @Column(name="favicon_url", length=1000) private String faviconUrl;
    @Column(name="primary_color", length=30) private String primaryColor;
    @Column(name="secondary_color", length=30) private String secondaryColor;
    @Column(name="support_email", length=200) private String supportEmail;
    @Column(name="support_mobile", length=30) private String supportMobile;
}
