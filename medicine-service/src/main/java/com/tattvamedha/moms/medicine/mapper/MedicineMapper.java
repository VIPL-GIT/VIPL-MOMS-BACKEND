package com.tattvamedha.moms.medicine.mapper;

import com.tattvamedha.moms.medicine.dto.response.MedicineResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineRequest;
import com.tattvamedha.moms.medicine.entity.Medicine;
import org.mapstruct.*;

/** MapStruct mapper for Medicine. */
@Mapper(config = PlatformMapperConfig.class)
public interface MedicineMapper {

    
    MedicineResponse toResponse(Medicine entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "medicineCode", source = "medicineCode")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "genericName", source = "genericName")
    @Mapping(target = "brandName", source = "brandName")
    @Mapping(target = "manufacturer", source = "manufacturer")
    @Mapping(target = "strength", source = "strength")
    @Mapping(target = "dosageForm", source = "dosageForm")
    @Mapping(target = "unitOfIssue", source = "unitOfIssue")
    @Mapping(target = "scheduleCategory", source = "scheduleCategory")
    @Mapping(target = "controlledSubstance", source = "controlledSubstance")
    @Mapping(target = "highAlert", source = "highAlert")
    @Mapping(target = "requiresColdChain", source = "requiresColdChain")
    @Mapping(target = "hsnCode", source = "hsnCode")
    @Mapping(target = "gstPercent", source = "gstPercent")
    @Mapping(target = "mrp", source = "mrp")
    @Mapping(target = "billingServiceId", source = "billingServiceId")
    @Mapping(target = "warnings", source = "warnings")
    Medicine toEntity(MedicineRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "genericName", source = "genericName")
    @Mapping(target = "brandName", source = "brandName")
    @Mapping(target = "manufacturer", source = "manufacturer")
    @Mapping(target = "strength", source = "strength")
    @Mapping(target = "dosageForm", source = "dosageForm")
    @Mapping(target = "unitOfIssue", source = "unitOfIssue")
    @Mapping(target = "scheduleCategory", source = "scheduleCategory")
    @Mapping(target = "controlledSubstance", source = "controlledSubstance")
    @Mapping(target = "highAlert", source = "highAlert")
    @Mapping(target = "requiresColdChain", source = "requiresColdChain")
    @Mapping(target = "hsnCode", source = "hsnCode")
    @Mapping(target = "gstPercent", source = "gstPercent")
    @Mapping(target = "mrp", source = "mrp")
    @Mapping(target = "billingServiceId", source = "billingServiceId")
    @Mapping(target = "warnings", source = "warnings")
    void update(MedicineRequest request, @MappingTarget Medicine entity);
}
