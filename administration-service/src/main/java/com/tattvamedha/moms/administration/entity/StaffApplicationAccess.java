package com.tattvamedha.moms.administration.entity;

import com.tattvamedha.moms.administration.entity.enums.InvitationChannel;
import com.tattvamedha.moms.administration.entity.enums.PortalAccessStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "staff_application_access")
public class StaffApplicationAccess extends BaseEntity {

    @Column(name = "staff_id", nullable = false, unique = true)
    private UUID staffId;

    @Column(name = "auth_user_id")
    private UUID authUserId;

    @Column(name = "web_access_enabled", nullable = false)
    private boolean webAccessEnabled;

    @Column(name = "mobile_access_enabled", nullable = false)
    private boolean mobileAccessEnabled;

    @Enumerated(EnumType.STRING)
    @Column(name = "access_status", nullable = false, length = 40)
    private PortalAccessStatus accessStatus = PortalAccessStatus.NOT_PROVISIONED;

    @Enumerated(EnumType.STRING)
    @Column(name = "invitation_channel", nullable = false, length = 30)
    private InvitationChannel invitationChannel = InvitationChannel.NONE;

    @Column(name = "invitation_destination_masked", length = 220)
    private String invitationDestinationMasked;

    @Column(name = "last_provisioned_at")
    private Instant lastProvisionedAt;

    @Column(name = "last_access_sync_at")
    private Instant lastAccessSyncAt;

    @Column(name = "last_provisioning_error", length = 1000)
    private String lastProvisioningError;

    public UUID getStaffId() { return staffId; }
    public void setStaffId(UUID staffId) { this.staffId = staffId; }
    public UUID getAuthUserId() { return authUserId; }
    public void setAuthUserId(UUID authUserId) { this.authUserId = authUserId; }
    public boolean isWebAccessEnabled() { return webAccessEnabled; }
    public void setWebAccessEnabled(boolean webAccessEnabled) { this.webAccessEnabled = webAccessEnabled; }
    public boolean isMobileAccessEnabled() { return mobileAccessEnabled; }
    public void setMobileAccessEnabled(boolean mobileAccessEnabled) { this.mobileAccessEnabled = mobileAccessEnabled; }
    public PortalAccessStatus getAccessStatus() { return accessStatus; }
    public void setAccessStatus(PortalAccessStatus accessStatus) { this.accessStatus = accessStatus; }
    public InvitationChannel getInvitationChannel() { return invitationChannel; }
    public void setInvitationChannel(InvitationChannel invitationChannel) { this.invitationChannel = invitationChannel; }
    public String getInvitationDestinationMasked() { return invitationDestinationMasked; }
    public void setInvitationDestinationMasked(String invitationDestinationMasked) { this.invitationDestinationMasked = invitationDestinationMasked; }
    public Instant getLastProvisionedAt() { return lastProvisionedAt; }
    public void setLastProvisionedAt(Instant lastProvisionedAt) { this.lastProvisionedAt = lastProvisionedAt; }
    public Instant getLastAccessSyncAt() { return lastAccessSyncAt; }
    public void setLastAccessSyncAt(Instant lastAccessSyncAt) { this.lastAccessSyncAt = lastAccessSyncAt; }
    public String getLastProvisioningError() { return lastProvisioningError; }
    public void setLastProvisioningError(String lastProvisioningError) { this.lastProvisioningError = lastProvisioningError; }
}
