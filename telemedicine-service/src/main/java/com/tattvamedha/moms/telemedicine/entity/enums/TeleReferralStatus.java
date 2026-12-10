package com.tattvamedha.moms.telemedicine.entity.enums;

/** Spoke-to-hub referral lifecycle. */
public enum TeleReferralStatus {
    /** Waiting at the hub for a specialist to accept (or escalated to the next hub). */
    REQUESTED,
    /** A specialist has taken it; for LIVE referrals the video room is open. */
    ACCEPTED,
    /** The specialist's advice is back at the spoke. */
    ADVISED,
    /** The spoke has acted on the advice and closed the case. */
    CLOSED,
    DECLINED,
    CANCELLED;

    public boolean open() {
        return this == REQUESTED || this == ACCEPTED;
    }
}
