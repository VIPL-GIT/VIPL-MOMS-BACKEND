package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="staff_qualifications")
public class StaffQualification extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="qualification_type",nullable=false,length=80) private String qualificationType;
    @Column(name="degree_name",nullable=false,length=180) private String degreeName;
    @Column(name="field_of_study",length=180) private String fieldOfStudy;
    @Column(name="institution_name",nullable=false,length=220) private String institutionName;
    @Column(name="university_name",length=220) private String universityName;
    @Column(length=120) private String country;
    @Column(name="completed_year") private Integer completedYear;
    @Column(name="certificate_number",length=120) private String certificateNumber;
    @Column(nullable=false) private boolean verified;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public String getQualificationType(){return qualificationType;} public void setQualificationType(String v){qualificationType=v;}
    public String getDegreeName(){return degreeName;} public void setDegreeName(String v){degreeName=v;}
    public String getFieldOfStudy(){return fieldOfStudy;} public void setFieldOfStudy(String v){fieldOfStudy=v;}
    public String getInstitutionName(){return institutionName;} public void setInstitutionName(String v){institutionName=v;}
    public String getUniversityName(){return universityName;} public void setUniversityName(String v){universityName=v;}
    public String getCountry(){return country;} public void setCountry(String v){country=v;}
    public Integer getCompletedYear(){return completedYear;} public void setCompletedYear(Integer v){completedYear=v;}
    public String getCertificateNumber(){return certificateNumber;} public void setCertificateNumber(String v){certificateNumber=v;}
    public boolean isVerified(){return verified;} public void setVerified(boolean v){verified=v;}
}
