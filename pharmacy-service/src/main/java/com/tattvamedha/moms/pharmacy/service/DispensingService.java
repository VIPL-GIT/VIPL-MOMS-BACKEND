package com.tattvamedha.moms.pharmacy.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispensationDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispenseRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingCancellation;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingPrescription;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.PrescriptionDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReturnRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;
import java.util.UUID;

/** Prescription fulfilment (Flow G). */
public interface DispensingService {

    void receivePrescription(IncomingPrescription prescription, String idempotencyKey);

    void cancelPrescription(IncomingCancellation cancellation, String idempotencyKey);

    void discontinueItem(com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingItemDiscontinue event, String idempotencyKey);

    PageResponse<PharmacyPrescriptionResponse> queue(RxStatus status, UUID patientId, String q, int page, int size);

    PrescriptionDetail prescription(UUID id);

    DispensationDetail dispense(UUID prescriptionId, DispenseRequest request);

    DispensationDetail processReturn(UUID dispensationId, ReturnRequest request);

    DispensationDetail dispensation(UUID dispensationId);
}
