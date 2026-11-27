package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:03:13+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class WardMapperImpl implements WardMapper {

    @Override
    public WardResponse toResponse(Ward entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        WardType wardType = null;
        UUID departmentId = null;
        String tariffClass = null;
        UUID bedChargeServiceId = null;
        String nursingStation = null;
        WardStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        wardType = entity.getWardType();
        departmentId = entity.getDepartmentId();
        tariffClass = entity.getTariffClass();
        bedChargeServiceId = entity.getBedChargeServiceId();
        nursingStation = entity.getNursingStation();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        WardResponse wardResponse = new WardResponse( id, tenantId, hospitalId, code, name, wardType, departmentId, tariffClass, bedChargeServiceId, nursingStation, status, createdAt, updatedAt, version );

        return wardResponse;
    }

    @Override
    public Ward toEntity(WardRequest request) {
        if ( request == null ) {
            return null;
        }

        Ward ward = new Ward();

        ward.setCode( request.code() );
        ward.setName( request.name() );
        ward.setWardType( request.wardType() );
        ward.setDepartmentId( request.departmentId() );
        ward.setTariffClass( request.tariffClass() );
        ward.setBedChargeServiceId( request.bedChargeServiceId() );
        ward.setNursingStation( request.nursingStation() );

        return ward;
    }

    @Override
    public void update(WardRequest request, Ward entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setWardType( request.wardType() );
        entity.setDepartmentId( request.departmentId() );
        entity.setTariffClass( request.tariffClass() );
        entity.setBedChargeServiceId( request.bedChargeServiceId() );
        entity.setNursingStation( request.nursingStation() );
    }
}
