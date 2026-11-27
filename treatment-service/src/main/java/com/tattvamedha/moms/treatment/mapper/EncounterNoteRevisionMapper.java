package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.EncounterNoteRevisionResponse;

import com.tattvamedha.moms.treatment.entity.EncounterNoteRevision;
import org.mapstruct.*;

/** MapStruct mapper for Note revision. */
@Mapper(config = PlatformMapperConfig.class)
public interface EncounterNoteRevisionMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    EncounterNoteRevisionResponse toResponse(EncounterNoteRevision entity);
}
