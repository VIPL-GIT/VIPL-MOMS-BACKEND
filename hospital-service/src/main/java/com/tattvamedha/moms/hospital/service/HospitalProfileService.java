package com.tattvamedha.moms.hospital.service;
import com.tattvamedha.moms.hospital.dto.request.*;import com.tattvamedha.moms.hospital.dto.response.*;import com.tattvamedha.moms.hospital.security.CurrentActor;import java.util.*;
public interface HospitalProfileService {
 HospitalAddressResponse addAddress(UUID id,HospitalAddressRequest r,CurrentActor a);List<HospitalAddressResponse> addresses(UUID id,CurrentActor a);
 HospitalContactResponse addContact(UUID id,HospitalContactRequest r,CurrentActor a);List<HospitalContactResponse> contacts(UUID id,CurrentActor a);
 HospitalLicenseResponse addLicense(UUID id,HospitalLicenseRequest r,CurrentActor a);List<HospitalLicenseResponse> licenses(UUID id,CurrentActor a);
 HospitalAccreditationResponse addAccreditation(UUID id,HospitalAccreditationRequest r,CurrentActor a);List<HospitalAccreditationResponse> accreditations(UUID id,CurrentActor a);
 OperatingHourResponse upsertHour(UUID id,OperatingHourRequest r,CurrentActor a);List<OperatingHourResponse> hours(UUID id,CurrentActor a);
 HospitalAddressResponse updateAddress(UUID id,UUID itemId,HospitalAddressRequest r,CurrentActor a);void deleteAddress(UUID id,UUID itemId,CurrentActor a);
 HospitalContactResponse updateContact(UUID id,UUID itemId,HospitalContactRequest r,CurrentActor a);void deleteContact(UUID id,UUID itemId,CurrentActor a);
 HospitalLicenseResponse updateLicense(UUID id,UUID itemId,HospitalLicenseRequest r,CurrentActor a);void deleteLicense(UUID id,UUID itemId,CurrentActor a);
 HospitalAccreditationResponse updateAccreditation(UUID id,UUID itemId,HospitalAccreditationRequest r,CurrentActor a);void deleteAccreditation(UUID id,UUID itemId,CurrentActor a);
}
