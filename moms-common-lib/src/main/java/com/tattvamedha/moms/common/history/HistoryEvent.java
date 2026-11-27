package com.tattvamedha.moms.common.history;

import java.time.Instant;
import java.util.UUID;

/**
 * One entry of a patient's (or a clinician's) clinical timeline, read from the service that owns the record.
 * Nothing here is copied into another database: the owning service builds the event on request from its own
 * tables, so the timeline always shows the current authoritative state.
 *
 * @param eventId       stable, unique id: {@code <sourceService>:<eventKey>} (also the de-duplication key)
 * @param eventKey      unique within the source service, e.g. {@code ENCOUNTER_COMPLETED:<encounterId>}
 * @param eventType     what happened (ENCOUNTER_COMPLETED, LAB_RESULT_VERIFIED, ADMITTED, BED_TRANSFER ...)
 * @param category      timeline filter group: APPOINTMENT, CONSULTATION, DIAGNOSIS, PRESCRIPTION, INVESTIGATION,
 *                      PROCEDURE, ADMISSION, MEDICATION, DOCUMENT, BILLING, ALLERGY
 * @param patientName   name as recorded on the source record (shown only to users allowed to see the patient)
 * @param occurredAt    when it happened clinically (ordering key)
 * @param recordedAt    when it was entered into MOMS
 * @param actorRole     role of {@code actorId} in the event (TREATING, PRESCRIBER, ORDERING, VERIFYING, SURGEON ...)
 * @param summary       safe one-line text (no clinical notes, no results)
 * @param patientVisible whether the event may be shown in the MOMS Patient app
 */
public record HistoryEvent(
        String eventId,
        String eventKey,
        String eventType,
        String category,
        UUID patientId,
        String patientName,
        UUID hospitalId,
        UUID encounterId,
        UUID admissionId,
        UUID actorId,
        String actorName,
        String actorRole,
        Instant occurredAt,
        Instant recordedAt,
        String status,
        String sourceService,
        String entityType,
        UUID entityId,
        String summary,
        boolean patientVisible) {
}
