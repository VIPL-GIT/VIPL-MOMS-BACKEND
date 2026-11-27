package com.tattvamedha.moms.medicine.mapper;

import com.tattvamedha.moms.medicine.dto.response.MedicineIngredientResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineIngredientRequest;
import com.tattvamedha.moms.medicine.entity.MedicineIngredient;
import org.mapstruct.*;

/** MapStruct mapper for Medicine ingredient. */
@Mapper(config = PlatformMapperConfig.class)
public interface MedicineIngredientMapper {

    @Mapping(target = "medicineId", source = "medicine.id")
    MedicineIngredientResponse toResponse(MedicineIngredient entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "ingredientName", source = "ingredientName")
    @Mapping(target = "amount", source = "amount")
    MedicineIngredient toEntity(MedicineIngredientRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "ingredientName", source = "ingredientName")
    @Mapping(target = "amount", source = "amount")
    void update(MedicineIngredientRequest request, @MappingTarget MedicineIngredient entity);
}
