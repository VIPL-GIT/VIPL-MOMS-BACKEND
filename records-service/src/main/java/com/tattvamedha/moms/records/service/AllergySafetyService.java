package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckRequest;
import com.tattvamedha.moms.records.dto.RecordsDtos.AllergyCheckResult;
import com.tattvamedha.moms.records.dto.RecordsDtos.PatientSafetySummary;
import java.util.UUID;

/** Allergy safety check for prescribing, and the safety banner shown when a clinician opens a patient. */
public interface AllergySafetyService {

    AllergyCheckResult check(AllergyCheckRequest request);

    PatientSafetySummary safetySummary(UUID patientId);
}
