package com.tattvamedha.moms.laboratory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.LabDtos.EnterResultsRequest;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingCancellation;
import com.tattvamedha.moms.laboratory.dto.LabDtos.IncomingOrder;
import com.tattvamedha.moms.laboratory.dto.LabDtos.LabReport;
import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;
import java.util.UUID;

/** Laboratory order lifecycle (Flow F). */
public interface LabWorkflowService {

    void receiveOrder(IncomingOrder order, String idempotencyKey);

    void cancelFromClinic(IncomingCancellation cancellation, String idempotencyKey);

    PageResponse<LabOrderResponse> worklist(LabOrderStatus status, Priority priority, LabSection section, UUID patientId,
                                            String q, int page, int size);

    LabOrderResponse collectSample(UUID orderId);

    LabOrderResponse receiveSample(UUID orderId);

    LabOrderResponse rejectSample(UUID orderId, String reason);

    LabReport enterResults(UUID orderId, EnterResultsRequest request);

    LabReport verify(UUID orderId);

    LabReport report(UUID orderId);

    /** Result-entry form: order plus the active parameters of its test; links a late-configured test. */
    ResultForm resultForm(UUID orderId);

    record ResultForm(LabOrderResponse order, java.util.List<com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse> parameters,
                      String problemCode, String problem) {
    }

    /** A patient's laboratory investigations for the patient record, newest first (viewing is audited). */
    PageResponse<LabOrderResponse> patientHistory(UUID patientId, int page, int size);
}
