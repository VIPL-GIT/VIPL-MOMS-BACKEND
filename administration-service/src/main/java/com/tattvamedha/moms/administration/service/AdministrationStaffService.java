package com.tattvamedha.moms.administration.service;
import com.tattvamedha.moms.administration.dto.request.*; import com.tattvamedha.moms.administration.dto.response.*; import com.tattvamedha.moms.administration.entity.enums.*; import com.tattvamedha.moms.administration.security.CurrentActor;
import java.util.*; import org.springframework.data.domain.*;
public interface AdministrationStaffService {
 StaffResponse create(CreateStaffRequest request,CurrentActor actor);
 StaffSelfProfileResponse myProfile(CurrentActor actor);
 StaffSelfProfileResponse updateMyPersonalDetails(UpdateMyPersonalDetailsRequest request,CurrentActor actor);
 StaffSelfProfileResponse updateMyContactDetails(UpdateMyContactDetailsRequest request,CurrentActor actor);
 StaffSelfProfileResponse syncMyAuthContacts(CurrentActor actor);
 Page<StaffResponse> list(UUID tenantId,UUID hospitalId,UUID departmentId,StaffType staffType,StaffStatus status,EmploymentType employmentType,String search,Pageable pageable,CurrentActor actor);
 StaffResponse get(UUID id,CurrentActor actor); StaffResponse setPhoto(UUID id,UUID fileId,CurrentActor actor); StaffResponse update(UUID id,UpdateStaffRequest request,CurrentActor actor); StaffResponse changeStatus(UUID id,ChangeStaffStatusRequest request,CurrentActor actor);
 List<HospitalAssignmentResponse> hospitalAssignments(UUID id,CurrentActor actor); HospitalAssignmentResponse addHospitalAssignment(UUID id,StaffHospitalAssignmentRequest request,CurrentActor actor); void removeHospitalAssignment(UUID id,UUID assignmentId,CurrentActor actor);
 List<DepartmentAssignmentResponse> departmentAssignments(UUID id,CurrentActor actor); DepartmentAssignmentResponse addDepartmentAssignment(UUID id,StaffDepartmentAssignmentRequest request,CurrentActor actor); void removeDepartmentAssignment(UUID id,UUID assignmentId,CurrentActor actor);
 ProfessionalProfileResponse professionalProfile(UUID id,CurrentActor actor); ProfessionalProfileResponse upsertProfessionalProfile(UUID id,ProfessionalProfileRequest request,CurrentActor actor);
 List<QualificationResponse> qualifications(UUID id,CurrentActor actor); QualificationResponse addQualification(UUID id,QualificationRequest request,CurrentActor actor); void removeQualification(UUID id,UUID itemId,CurrentActor actor);
 List<DocumentResponse> documents(UUID id,CurrentActor actor); DocumentResponse addDocument(UUID id,DocumentRequest request,CurrentActor actor); void removeDocument(UUID id,UUID itemId,CurrentActor actor);
 List<EmergencyContactResponse> emergencyContacts(UUID id,CurrentActor actor); EmergencyContactResponse addEmergencyContact(UUID id,EmergencyContactRequest request,CurrentActor actor); void removeEmergencyContact(UUID id,UUID itemId,CurrentActor actor);
 QualificationResponse updateQualification(UUID id,UUID itemId,QualificationRequest request,CurrentActor actor);
 DocumentResponse updateDocument(UUID id,UUID itemId,DocumentRequest request,CurrentActor actor);
 EmergencyContactResponse updateEmergencyContact(UUID id,UUID itemId,EmergencyContactRequest request,CurrentActor actor);
 List<ShiftAssignmentResponse> shifts(UUID id,CurrentActor actor); ShiftAssignmentResponse addShift(UUID id,ShiftAssignmentRequest request,CurrentActor actor); void removeShift(UUID id,UUID itemId,CurrentActor actor);
 com.tattvamedha.moms.common.api.PageResponse<LeaveResponse> leaves(UUID id, int page, int size, CurrentActor actor); LeaveResponse addLeave(UUID id,LeaveRequest request,CurrentActor actor); LeaveResponse decideLeave(UUID id,UUID leaveId,LeaveDecisionRequest request,CurrentActor actor);
 com.tattvamedha.moms.common.api.PageResponse<StaffStatusHistoryResponse> history(UUID id, int page, int size, CurrentActor actor); com.tattvamedha.moms.common.api.PageResponse<StaffAuditResponse> audit(UUID id, int page, int size, CurrentActor actor);
}
