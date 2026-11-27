package com.tattvamedha.moms.tenant.entity;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity @Table(name="tenant_status_history", indexes=@Index(name="idx_tenant_status_history", columnList="tenant_id,created_at"))
public class TenantStatusHistory extends BaseEntity {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Enumerated(EnumType.STRING) @Column(name="from_status", length=40) private TenantStatus fromStatus;
    @Enumerated(EnumType.STRING) @Column(name="to_status", nullable=false, length=40) private TenantStatus toStatus;
    @Column(nullable=false, length=500) private String reason;
    @Column(name="changed_by", nullable=false) private UUID changedBy;
}
