package com.tattvamedha.moms.consumer.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Lifecycle history of a patient identity: status changes and merges in and out. */
public record PatientHistoryResponse(List<StatusChange> statusChanges, List<Merge> mergedIntoThis, Merge mergedInto) {
    public record StatusChange(UUID id, String fromStatus, String toStatus, String reason, UUID changedBy,
                               UUID hospitalId, Instant changedAt) { }
    public record Merge(UUID id, UUID sourcePatientId, String sourceUhid, String sourceName, UUID survivorPatientId,
                        String survivorUhid, String survivorName, String reason, int movedRegistrations,
                        int movedContacts, String filledFields, UUID mergedBy, Instant mergedAt) { }
}
