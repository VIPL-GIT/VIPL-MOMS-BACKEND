package com.tattvamedha.moms.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

/**
 * Per-user authorities synchronized from Administration Service.
 *
 * <p>Business roles remain in the normal RBAC tables while fine-grained
 * read/create/update/delete/approve/export rights can vary per staff member.</p>
 */
@Entity
@Table(
        name = "auth_staff_authority_grants",
        indexes = @Index(name = "idx_staff_authority_user", columnList = "user_account_id"),
        uniqueConstraints = @UniqueConstraint(
                name = "uk_staff_authority_user_code",
                columnNames = {"user_account_id", "authority_code"}))
public class StaffAuthorityGrant extends BaseEntity {

    @Column(name = "user_account_id", nullable = false)
    private UUID userAccountId;

    @Column(name = "authority_code", nullable = false, length = 160)
    private String authorityCode;

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }

    public String getAuthorityCode() { return authorityCode; }
    public void setAuthorityCode(String authorityCode) { this.authorityCode = authorityCode; }
}
