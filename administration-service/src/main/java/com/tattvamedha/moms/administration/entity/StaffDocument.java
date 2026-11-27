package com.tattvamedha.moms.administration.entity;
import com.tattvamedha.moms.administration.entity.enums.DocumentType;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
@Entity @Table(name="staff_documents")
public class StaffDocument extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Enumerated(EnumType.STRING) @Column(name="document_type",nullable=false,length=60) private DocumentType documentType;
    @Column(name="document_name",nullable=false,length=180) private String documentName;
    @Column(name="document_number",length=120) private String documentNumber;
    @Column(name="file_name",length=255) private String fileName;
    @Column(name="storage_key",length=500) private String storageKey;
    @Column(name="issue_date") private LocalDate issueDate;
    @Column(name="expiry_date") private LocalDate expiryDate;
    @Column(nullable=false) private boolean verified;
    @Column(length=500) private String notes;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public DocumentType getDocumentType(){return documentType;} public void setDocumentType(DocumentType v){documentType=v;}
    public String getDocumentName(){return documentName;} public void setDocumentName(String v){documentName=v;}
    public String getDocumentNumber(){return documentNumber;} public void setDocumentNumber(String v){documentNumber=v;}
    public String getFileName(){return fileName;} public void setFileName(String v){fileName=v;}
    public String getStorageKey(){return storageKey;} public void setStorageKey(String v){storageKey=v;}
    public LocalDate getIssueDate(){return issueDate;} public void setIssueDate(LocalDate v){issueDate=v;}
    public LocalDate getExpiryDate(){return expiryDate;} public void setExpiryDate(LocalDate v){expiryDate=v;}
    public boolean isVerified(){return verified;} public void setVerified(boolean v){verified=v;}
    public String getNotes(){return notes;} public void setNotes(String v){notes=v;}
}
