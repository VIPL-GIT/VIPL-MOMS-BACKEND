package com.tattvamedha.moms.administration.mapper;
import com.tattvamedha.moms.administration.dto.response.*; import com.tattvamedha.moms.administration.entity.*; import org.springframework.stereotype.Component;
@Component
public class StaffMapper {
 public StaffResponse staff(Staff s){return new StaffResponse(
  s.getId(),s.getTenantId(),s.getPersonId(),s.getEmployeeCode(),
  s.getFirstName(),s.getMiddleName(),s.getLastName(),s.getDisplayName(),
  s.getDateOfBirth(),s.getGender(),s.getBloodGroup(),
  s.getStaffType(),s.getEmploymentType(),s.getDesignation(),s.getJobTitle(),
  s.getWorkEmail(),s.getMobile(),s.getPersonalEmail(),s.getAlternateMobile(),
  s.getAddressLine1(),s.getAddressLine2(),s.getCity(),s.getState(),s.getPostalCode(),s.getCountry(),
  s.getJoiningDate(),s.getEndDate(),s.getStatus(),s.getReportingManagerStaffId(),s.getReportingManagerDisplayName(),
  s.getPrimaryHospitalId(),s.getPrimaryHospitalName(),s.getPrimaryDepartmentId(),s.getPrimaryDepartmentName(),
  s.getNotes(),s.getCreatedAt(),s.getUpdatedAt(),s.getPhotoFileId());}
 public HospitalAssignmentResponse hospital(StaffHospitalAssignment a){return new HospitalAssignmentResponse(a.getId(),a.getHospitalId(),a.getHospitalName(),a.getAssignmentRole(),a.getDesignation(),a.getStartDate(),a.getEndDate(),a.isPrimaryAssignment(),a.isActive(),a.getCreatedAt());}
 public DepartmentAssignmentResponse department(StaffDepartmentAssignment a){return new DepartmentAssignmentResponse(a.getId(),a.getHospitalId(),a.getHospitalName(),a.getDepartmentId(),a.getDepartmentName(),a.getRoleTitle(),a.getStartDate(),a.getEndDate(),a.isPrimaryAssignment(),a.isActive(),a.getCreatedAt());}
 public ProfessionalProfileResponse professional(StaffProfessionalProfile p){return new ProfessionalProfileResponse(p.getId(),p.getProfessionType(),p.getPrimarySpecialty(),p.getSecondarySpecialty(),p.getRegistrationCouncil(),p.getRegistrationNumber(),p.getRegistrationRegion(),p.getRegistrationValidFrom(),p.getRegistrationValidUntil(),p.isPrescribingAuthority(),p.getClinicalPrivileges(),p.isVerified(),p.getVerifiedAt(),p.getVerifiedBy(),p.getUpdatedAt());}
 public QualificationResponse qualification(StaffQualification q){return new QualificationResponse(q.getId(),q.getQualificationType(),q.getDegreeName(),q.getFieldOfStudy(),q.getInstitutionName(),q.getUniversityName(),q.getCountry(),q.getCompletedYear(),q.getCertificateNumber(),q.isVerified(),q.getCreatedAt());}
 public DocumentResponse document(StaffDocument d){return new DocumentResponse(d.getId(),d.getDocumentType(),d.getDocumentName(),d.getDocumentNumber(),d.getFileName(),d.getStorageKey(),d.getIssueDate(),d.getExpiryDate(),d.isVerified(),d.getNotes(),d.getCreatedAt());}
 public EmergencyContactResponse contact(StaffEmergencyContact c){return new EmergencyContactResponse(c.getId(),c.getContactName(),c.getRelationship(),c.getMobile(),c.getAlternateMobile(),c.isPrimaryContact(),c.getCreatedAt());}
 public ShiftAssignmentResponse shift(StaffShiftAssignment s){return new ShiftAssignmentResponse(s.getId(),s.getHospitalId(),s.getHospitalName(),s.getDepartmentId(),s.getDepartmentName(),s.getShiftName(),s.getDayOfWeek(),s.getStartTime(),s.getEndTime(),s.getEffectiveFrom(),s.getEffectiveTo(),s.isActive(),s.getCreatedAt());}
 public LeaveResponse leave(StaffLeaveRecord l){return new LeaveResponse(l.getId(),l.getLeaveType(),l.getFromDate(),l.getToDate(),l.getReason(),l.getStatus(),l.getApproverStaffId(),l.getApproverDisplayName(),l.getDecisionAt(),l.getDecisionNotes(),l.getCreatedAt());}
}
