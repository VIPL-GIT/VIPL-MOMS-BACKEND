package com.tattvamedha.moms.audit.mapper;

import com.tattvamedha.moms.audit.dto.response.AuditRecordResponse;

import com.tattvamedha.moms.audit.entity.AuditRecord;
import org.mapstruct.*;

/** MapStruct mapper for Audit record. */
@Mapper(config = PlatformMapperConfig.class)
public interface AuditRecordMapper {

    
    AuditRecordResponse toResponse(AuditRecord entity);
}
