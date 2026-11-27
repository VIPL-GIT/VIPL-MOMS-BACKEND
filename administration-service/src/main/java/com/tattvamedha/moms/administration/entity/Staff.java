package com.tattvamedha.moms.administration.entity;

import com.tattvamedha.moms.administration.entity.enums.*;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "staff")
public class Staff extends BaseEntity {
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "person_id")
    private UUID personId;
    @Column(name = "employee_code", nullable = false, length = 60)
    private String employeeCode;
    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;
    @Column(name = "middle_name", length = 100)
    private String middleName;
    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;
    @Column(name = "display_name", nullable = false, length = 220)
    private String displayName;
    @Enumerated(EnumType.STRING)
    @Column(name = "staff_type", nullable = false, length = 50)
    private StaffType staffType;
    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false, length = 40)
    private EmploymentType employmentType;
    @Column(length = 120)
    private String designation;
    @Column(name = "job_title", length = 160)
    private String jobTitle;
    @Column(name = "work_email", length = 200)
    private String workEmail;
    @Column(name = "personal_email", length = 200)
    private String personalEmail;
    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Gender gender;
    @Enumerated(EnumType.STRING)
    @Column(name = "blood_group", length = 30)
    private BloodGroup bloodGroup;
    @Column(length = 30)
    private String mobile;
    @Column(name = "alternate_mobile", length = 30)
    private String alternateMobile;
    @Column(name = "address_line1", length = 220)
    private String addressLine1;
    @Column(name = "address_line2", length = 220)
    private String addressLine2;
    @Column(length = 120)
    private String city;
    @Column(length = 120)
    private String state;
    @Column(name = "postal_code", length = 20)
    private String postalCode;
    @Column(length = 120)
    private String country;
    @Column(name = "joining_date", nullable = false)
    private LocalDate joiningDate;
    @Column(name = "end_date")
    private LocalDate endDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StaffStatus status = StaffStatus.DRAFT;
    @Column(name = "reporting_manager_staff_id")
    private UUID reportingManagerStaffId;
    @Column(name = "reporting_manager_display_name", length = 220)
    private String reportingManagerDisplayName;
    @Column(name = "primary_hospital_id")
    private UUID primaryHospitalId;
    @Column(name = "primary_hospital_name", length = 220)
    private String primaryHospitalName;
    @Column(name = "photo_file_id")
    private UUID photoFileId;
    @Column(name = "primary_department_id")
    private UUID primaryDepartmentId;
    @Column(name = "primary_department_name", length = 220)
    private String primaryDepartmentName;
    @Column(length = 1000)
    private String notes;
    @Column(nullable = false)
    private boolean deleted;

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID v) {
        tenantId = v;
    }

    public UUID getPersonId() {
        return personId;
    }

    public void setPersonId(UUID v) {
        personId = v;
    }

    public String getEmployeeCode() {
        return employeeCode;
    }

    public void setEmployeeCode(String v) {
        employeeCode = v;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String v) {
        firstName = v;
    }

    public String getMiddleName() {
        return middleName;
    }

    public void setMiddleName(String v) {
        middleName = v;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String v) {
        lastName = v;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String v) {
        displayName = v;
    }

    public StaffType getStaffType() {
        return staffType;
    }

    public void setStaffType(StaffType v) {
        staffType = v;
    }

    public EmploymentType getEmploymentType() {
        return employmentType;
    }

    public void setEmploymentType(EmploymentType v) {
        employmentType = v;
    }

    public String getDesignation() {
        return designation;
    }

    public void setDesignation(String v) {
        designation = v;
    }

    public String getJobTitle() {
        return jobTitle;
    }

    public void setJobTitle(String v) {
        jobTitle = v;
    }

    public String getWorkEmail() {
        return workEmail;
    }

    public void setWorkEmail(String v) {
        workEmail = v;
    }

    public String getPersonalEmail() {
        return personalEmail;
    }

    public void setPersonalEmail(String v) {
        personalEmail = v;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate v) {
        dateOfBirth = v;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender v) {
        gender = v;
    }

    public BloodGroup getBloodGroup() {
        return bloodGroup;
    }

    public void setBloodGroup(BloodGroup v) {
        bloodGroup = v;
    }

    public String getMobile() {
        return mobile;
    }

    public void setMobile(String v) {
        mobile = v;
    }

    public String getAlternateMobile() {
        return alternateMobile;
    }

    public void setAlternateMobile(String v) {
        alternateMobile = v;
    }

    public String getAddressLine1() {
        return addressLine1;
    }

    public void setAddressLine1(String v) {
        addressLine1 = v;
    }

    public String getAddressLine2() {
        return addressLine2;
    }

    public void setAddressLine2(String v) {
        addressLine2 = v;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String v) {
        city = v;
    }

    public String getState() {
        return state;
    }

    public void setState(String v) {
        state = v;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String v) {
        postalCode = v;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String v) {
        country = v;
    }

    public LocalDate getJoiningDate() {
        return joiningDate;
    }

    public void setJoiningDate(LocalDate v) {
        joiningDate = v;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate v) {
        endDate = v;
    }

    public StaffStatus getStatus() {
        return status;
    }

    public void setStatus(StaffStatus v) {
        status = v;
    }

    public UUID getReportingManagerStaffId() {
        return reportingManagerStaffId;
    }

    public void setReportingManagerStaffId(UUID v) {
        reportingManagerStaffId = v;
    }

    public String getReportingManagerDisplayName() {
        return reportingManagerDisplayName;
    }

    public void setReportingManagerDisplayName(String v) {
        reportingManagerDisplayName = v;
    }

    public UUID getPrimaryHospitalId() {
        return primaryHospitalId;
    }

    public void setPrimaryHospitalId(UUID v) {
        primaryHospitalId = v;
    }

    public String getPrimaryHospitalName() {
        return primaryHospitalName;
    }

    public void setPrimaryHospitalName(String v) {
        primaryHospitalName = v;
    }

    public UUID getPrimaryDepartmentId() {
        return primaryDepartmentId;
    }

    public void setPrimaryDepartmentId(UUID v) {
        primaryDepartmentId = v;
    }

    public String getPrimaryDepartmentName() {
        return primaryDepartmentName;
    }

    public void setPrimaryDepartmentName(String v) {
        primaryDepartmentName = v;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String v) {
        notes = v;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public void setDeleted(boolean v) {
        deleted = v;
    }

    public UUID getPhotoFileId() {
        return photoFileId;
    }

    public void setPhotoFileId(UUID photoFileId) {
        this.photoFileId = photoFileId;
    }
}
