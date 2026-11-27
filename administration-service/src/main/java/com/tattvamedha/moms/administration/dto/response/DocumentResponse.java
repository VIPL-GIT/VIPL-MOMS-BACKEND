package com.tattvamedha.moms.administration.dto.response;
import com.tattvamedha.moms.administration.entity.enums.DocumentType; import java.time.*; import java.util.UUID;
public record DocumentResponse(UUID id,DocumentType documentType,String documentName,String documentNumber,String fileName,String storageKey,LocalDate issueDate,LocalDate expiryDate,boolean verified,String notes,Instant createdAt) {}
