package com.tattvamedha.moms.tenant.entity;
import com.tattvamedha.moms.tenant.entity.enums.SubscriptionStatus;
import jakarta.persistence.*;
import java.time.*;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity
@Table(name="tenant_subscriptions", indexes=@Index(name="idx_subscription_tenant_status", columnList="tenant_id,status"))
public class TenantSubscription extends BaseEntity {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Column(name="plan_code", nullable=false, length=80) private String planCode;
    @Column(name="plan_name", nullable=false, length=150) private String planName;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=30) private SubscriptionStatus status;
    @Column(name="starts_on", nullable=false) private LocalDate startsOn;
    @Column(name="ends_on") private LocalDate endsOn;
    @Column(name="maximum_hospitals") private Integer maximumHospitals;
    @Column(name="maximum_users") private Integer maximumUsers;
    @Column(name="auto_renew", nullable=false) private boolean autoRenew;
    @Column(name="notes", length=1000) private String notes;
}
