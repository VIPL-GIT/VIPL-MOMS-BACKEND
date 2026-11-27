package com.tattvamedha.moms.tenant.entity;

import java.util.UUID;

import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tenants", indexes = {
        @Index(name = "idx_tenant_status", columnList = "status"),
        @Index(name = "idx_tenant_name", columnList = "tenant_name")
})
public class Tenant extends BaseEntity {
    @Column(name = "tenant_code", nullable = false, unique = true, length = 50)
    private String tenantCode;

    @Column(name = "tenant_name", nullable = false, length = 200)
    private String tenantName;

    @Column(name = "legal_name", nullable = false, length = 250)
    private String legalName;

    @Column(name = "registration_number", length = 100)
    private String registrationNumber;

    @Column(name = "tax_number", length = 100)
    private String taxNumber;

    @Column(length = 200)
    private String email;

    @Column(length = 30)
    private String mobile;

    @Column(length = 300)
    private String website;

    @Column(name = "logo_url", length = 1000)
    private String logoUrl;

    /** The logo in the central file store (records-service); null when none. */
    @Column(name = "logo_file_id")
    private UUID logoFileId;

    @Column(nullable = false, length = 80)
    private String timezone;

    @Column(nullable = false, length = 10)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private TenantStatus status = TenantStatus.DRAFT;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "terminated_at")
    private Instant terminatedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;
}
