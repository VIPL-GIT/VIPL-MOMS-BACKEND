package com.tattvamedha.moms.servicecatalog.mapper;

import org.mapstruct.MapperConfig;
import org.mapstruct.ReportingPolicy;

/** Shared MapStruct settings: Spring beans, and compile errors for any unmapped response property. */
@MapperConfig(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR,
        unmappedSourcePolicy = ReportingPolicy.IGNORE)
public interface PlatformMapperConfig {
}
