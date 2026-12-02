package com.tattvamedha.moms.integration.abdm.gateway;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The one boundary through which MOMS talks to ABDM. Two implementations:
 * <ul>
 *   <li>{@link MockAbdmGateway}: a local simulator with synthetic identities. Everything it returns is labelled MOCK
 *       and is never presented as government-verified.</li>
 *   <li>{@link LiveAbdmGateway}: the ABDM sandbox or production gateway. It needs client credentials issued by
 *       ABDM (environment variables only) and refuses every operation it has not been built and tested for.</li>
 * </ul>
 * Inputs and outputs carry no OTP beyond the single call that forwards it, and no Aadhaar number at all.
 */
public interface AbdmGateway {

    /** MOCK, SANDBOX or PRODUCTION. */
    String environment();

    /** What the settings page shows: READY, AWAITING_CREDENTIALS, NOT_CONFIGURED or NOT_IMPLEMENTED, with a message. */
    Readiness readiness();

    /** Checks that the gateway answers with the configured credentials (session token only). */
    Readiness testConnection();

    OtpChallenge requestOtp(String method, String identifier);

    VerifiedProfile verifyOtp(String method, String transactionRef, String otp);

    /** HIP-initiated linking of care contexts to a linked ABHA address. */
    LinkResult linkCareContexts(String hipId, String abhaAddress, String patientReference, List<CareContextRef> contexts);

    /** HIU consent request. */
    ConsentResult requestConsent(String hiuId, String abhaAddress, ConsentDraft draft);

    /** HIU data fetch against a granted artefact: the decrypted FHIR bundles. */
    List<FetchedRecord> fetchHealthInformation(String hiuId, String artefactRef, String abhaAddress, List<String> hiTypes,
                                               LocalDate from, LocalDate to);

    record Readiness(String state, String message) {
    }

    record OtpChallenge(String transactionRef, String destinationMasked, Instant expiresAt, String hint) {
    }

    /** {@code verified=false} carries the reason; {@code attemptsLeft} applies to wrong codes. */
    record VerifiedProfile(boolean verified, String failureReason, boolean retryable, String abhaNumber, String abhaAddress,
                           String fullName, String gender, Integer yearOfBirth, String mobileMasked) {
    }

    record CareContextRef(String reference, String display, String hiType) {
    }

    record LinkResult(boolean linked, String message) {
    }

    record ConsentDraft(String purposeCode, List<String> hiTypes, LocalDate from, LocalDate to, Instant dataEraseAt,
                        String requesterName) {
    }

    record ConsentResult(boolean accepted, String gatewayRequestId, String consentRequestId, String message) {
    }

    record FetchedRecord(String sourceHipId, String sourceHipName, String careContextReference, String hiType, String title,
                         LocalDate recordDate, String fhirBundleJson) {
    }

    /** An operation this gateway cannot perform (not configured, not implemented, or refused by ABDM). */
    class AbdmUnavailableException extends RuntimeException {
        private final String code;

        public AbdmUnavailableException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
