package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryRequest;
import com.tattvamedha.moms.records.entity.ProblemListEntry;
import org.mapstruct.*;

/** MapStruct mapper for Problem. */
@Mapper(config = PlatformMapperConfig.class)
public interface ProblemListEntryMapper {

    
    ProblemListEntryResponse toResponse(ProblemListEntry entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "patientId", source = "patientId")
    @Mapping(target = "icd10Code", source = "icd10Code")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "onsetDate", source = "onsetDate")
    @Mapping(target = "resolvedDate", source = "resolvedDate")
    @Mapping(target = "notes", source = "notes")
    ProblemListEntry toEntity(ProblemListEntryRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "icd10Code", source = "icd10Code")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "onsetDate", source = "onsetDate")
    @Mapping(target = "resolvedDate", source = "resolvedDate")
    @Mapping(target = "notes", source = "notes")
    void update(ProblemListEntryRequest request, @MappingTarget ProblemListEntry entity);
}
