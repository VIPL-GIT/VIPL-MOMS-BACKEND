package com.tattvamedha.moms.administration.entity;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
@Entity @Table(name="staff_professional_profiles")
public class StaffProfessionalProfile extends BaseEntity {
    @Column(name="staff_id",nullable=false,unique=true) private UUID staffId;
    @Enumerated(EnumType.STRING) @Column(name="profession_type",nullable=false,length=50) private StaffType professionType;
    @Column(name="primary_specialty",length=180) private String primarySpecialty;
    @Column(name="secondary_specialty",length=180) private String secondarySpecialty;
    @Column(name="registration_council",length=180) private String registrationCouncil;
    @Column(name="registration_number",length=120) private String registrationNumber;
    @Column(name="registration_region",length=120) private String registrationRegion;
    @Column(name="registration_valid_from") private LocalDate registrationValidFrom;
    @Column(name="registration_valid_until") private LocalDate registrationValidUntil;
    @Column(name="prescribing_authority",nullable=false) private boolean prescribingAuthority;
    @Column(name="clinical_privileges",length=2000) private String clinicalPrivileges;
    @Column(nullable=false) private boolean verified;
    @Column(name="verified_at") private Instant verifiedAt;
    @Column(name="verified_by") private UUID verifiedBy;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public StaffType getProfessionType(){return professionType;} public void setProfessionType(StaffType v){professionType=v;}
    public String getPrimarySpecialty(){return primarySpecialty;} public void setPrimarySpecialty(String v){primarySpecialty=v;}
    public String getSecondarySpecialty(){return secondarySpecialty;} public void setSecondarySpecialty(String v){secondarySpecialty=v;}
    public String getRegistrationCouncil(){return registrationCouncil;} public void setRegistrationCouncil(String v){registrationCouncil=v;}
    public String getRegistrationNumber(){return registrationNumber;} public void setRegistrationNumber(String v){registrationNumber=v;}
    public String getRegistrationRegion(){return registrationRegion;} public void setRegistrationRegion(String v){registrationRegion=v;}
    public LocalDate getRegistrationValidFrom(){return registrationValidFrom;} public void setRegistrationValidFrom(LocalDate v){registrationValidFrom=v;}
    public LocalDate getRegistrationValidUntil(){return registrationValidUntil;} public void setRegistrationValidUntil(LocalDate v){registrationValidUntil=v;}
    public boolean isPrescribingAuthority(){return prescribingAuthority;} public void setPrescribingAuthority(boolean v){prescribingAuthority=v;}
    public String getClinicalPrivileges(){return clinicalPrivileges;} public void setClinicalPrivileges(String v){clinicalPrivileges=v;}
    public boolean isVerified(){return verified;} public void setVerified(boolean v){verified=v;}
    public Instant getVerifiedAt(){return verifiedAt;} public void setVerifiedAt(Instant v){verifiedAt=v;}
    public UUID getVerifiedBy(){return verifiedBy;} public void setVerifiedBy(UUID v){verifiedBy=v;}
}
