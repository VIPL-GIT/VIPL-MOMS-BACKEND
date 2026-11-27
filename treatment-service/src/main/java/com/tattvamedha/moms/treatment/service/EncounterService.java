package com.tattvamedha.moms.treatment.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.AmendmentRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ClinicalNotesRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.DispenseEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.EncounterDetail;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OpenEncounterRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.OrderStatusEvent;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PlaceOrderRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescribeRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PrescriptionView;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.VitalSignsRequest;
import com.tattvamedha.moms.treatment.dto.request.ReferralRequest;
import com.tattvamedha.moms.treatment.dto.request.TreatmentPlanRequest;
import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;
import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterNoteRevisionResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Consultation workflow (Flow E): every clinical action is attached to one encounter. */
public interface EncounterService {

    EncounterResponse open(OpenEncounterRequest request);

    EncounterDetail detail(UUID encounterId);

    PageResponse<EncounterResponse> list(UUID patientId, UUID doctorId, EncounterStatus status, EncounterType type,
                                         LocalDate date, String q, int page, int size, String sort);

    EncounterResponse updateNotes(UUID encounterId, ClinicalNotesRequest request);

    EncounterResponse amend(UUID encounterId, AmendmentRequest request);

    List<EncounterNoteRevisionResponse> revisions(UUID encounterId);

    VitalSignResponse recordVitals(UUID encounterId, VitalSignsRequest request);

    DiagnosisResponse addDiagnosis(UUID encounterId, DiagnosisRequest request);

    DiagnosisResponse markDiagnosisInError(UUID encounterId, UUID diagnosisId);

    /** Amend a diagnosis of a completed encounter: original kept as SUPERSEDED, correction recorded with reason. */
    DiagnosisResponse amendDiagnosis(UUID encounterId, UUID diagnosisId,
                                     com.tattvamedha.moms.treatment.dto.ClinicalDtos.DiagnosisAmendmentRequest request);

    ClinicalOrderResponse placeOrder(UUID encounterId, PlaceOrderRequest request);

    ClinicalOrderResponse cancelOrder(UUID encounterId, UUID orderId, String reason);

    /** Phase 21: orders each laboratory, imaging and procedure component of a diagnostic package. */
    com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderResult orderPackage(UUID encounterId, com.tattvamedha.moms.treatment.dto.ClinicalDtos.PackageOrderRequest request);

    ClinicalOrderResponse completeProcedureOrder(UUID encounterId, UUID orderId, String resultSummary);

    PrescriptionView prescribe(UUID encounterId, PrescribeRequest request);

    PrescriptionView cancelPrescription(UUID prescriptionId, String reason);

    PrescriptionView prescription(UUID prescriptionId);

    TreatmentPlanResponse addPlan(UUID encounterId, TreatmentPlanRequest request);

    ReferralResponse refer(UUID encounterId, ReferralRequest request);

    EncounterResponse complete(UUID encounterId);

    EncounterResponse cancel(UUID encounterId, String reason);

    void onOrderStatus(OrderStatusEvent event, String idempotencyKey);

    void onDispensed(DispenseEvent event, String idempotencyKey);
}
