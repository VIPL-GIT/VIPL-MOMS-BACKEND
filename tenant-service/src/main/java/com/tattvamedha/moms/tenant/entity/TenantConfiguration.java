package com.tattvamedha.moms.tenant.entity;
import jakarta.persistence.*;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity
@Table(name="tenant_configurations",
       uniqueConstraints=@UniqueConstraint(name="uk_tenant_config_key", columnNames={"tenant_id","config_key"}))
public class TenantConfiguration extends BaseEntity {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="tenant_id", nullable=false)
    private Tenant tenant;
    @Column(name="config_key", nullable=false, length=150) private String configKey;
    @Column(name="config_value", nullable=false, columnDefinition="TEXT") private String configValue;
    @Column(name="value_type", nullable=false, length=30) private String valueType = "STRING";
    @Column(length=500) private String description;
    @Column(nullable=false) private boolean encrypted;
}
