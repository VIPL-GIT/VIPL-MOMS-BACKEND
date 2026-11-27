package com.tattvamedha.moms.radiology.mapper;

import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationRequest;
import com.tattvamedha.moms.radiology.dto.response.ImagingExaminationResponse;
import com.tattvamedha.moms.radiology.entity.ImagingExamination;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:46+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ImagingExaminationMapperImpl implements ImagingExaminationMapper {

    @Override
    public ImagingExaminationResponse toResponse(ImagingExamination entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        UUID serviceId = null;
        Modality modality = null;
        String bodyPart = null;
        boolean contrastRequired = false;
        String preparationInstructions = null;
        Integer durationMinutes = null;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        serviceId = entity.getServiceId();
        modality = entity.getModality();
        bodyPart = entity.getBodyPart();
        contrastRequired = entity.isContrastRequired();
        preparationInstructions = entity.getPreparationInstructions();
        durationMinutes = entity.getDurationMinutes();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ImagingExaminationResponse imagingExaminationResponse = new ImagingExaminationResponse( id, tenantId, hospitalId, code, name, serviceId, modality, bodyPart, contrastRequired, preparationInstructions, durationMinutes, status, createdAt, updatedAt, version );

        return imagingExaminationResponse;
    }

    @Override
    public ImagingExamination toEntity(ImagingExaminationRequest request) {
        if ( request == null ) {
            return null;
        }

        ImagingExamination imagingExamination = new ImagingExamination();

        imagingExamination.setCode( request.code() );
        imagingExamination.setName( request.name() );
        imagingExamination.setServiceId( request.serviceId() );
        imagingExamination.setModality( request.modality() );
        imagingExamination.setBodyPart( request.bodyPart() );
        if ( request.contrastRequired() != null ) {
            imagingExamination.setContrastRequired( request.contrastRequired() );
        }
        imagingExamination.setPreparationInstructions( request.preparationInstructions() );
        imagingExamination.setDurationMinutes( request.durationMinutes() );

        return imagingExamination;
    }

    @Override
    public void update(ImagingExaminationRequest request, ImagingExamination entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setServiceId( request.serviceId() );
        entity.setModality( request.modality() );
        entity.setBodyPart( request.bodyPart() );
        if ( request.contrastRequired() != null ) {
            entity.setContrastRequired( request.contrastRequired() );
        }
        entity.setPreparationInstructions( request.preparationInstructions() );
        entity.setDurationMinutes( request.durationMinutes() );
    }
}
