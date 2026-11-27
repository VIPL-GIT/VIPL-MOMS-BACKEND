package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.DocumentType;
import jakarta.validation.constraints.*; import java.time.LocalDate; import java.util.UUID;
public record DocumentRequest(@NotNull DocumentType documentType,@NotBlank @Size(max=180) String documentName,@Size(max=120) String documentNumber,@Size(max=255) String fileName,@Size(max=500) String storageKey,LocalDate issueDate,LocalDate expiryDate,boolean verified,@Size(max=500) String notes,UUID fileId) {}
