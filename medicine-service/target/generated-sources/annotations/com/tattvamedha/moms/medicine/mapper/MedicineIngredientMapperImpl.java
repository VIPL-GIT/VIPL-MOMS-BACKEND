package com.tattvamedha.moms.medicine.mapper;

import com.tattvamedha.moms.medicine.dto.request.MedicineIngredientRequest;
import com.tattvamedha.moms.medicine.dto.response.MedicineIngredientResponse;
import com.tattvamedha.moms.medicine.entity.Medicine;
import com.tattvamedha.moms.medicine.entity.MedicineIngredient;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:42+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class MedicineIngredientMapperImpl implements MedicineIngredientMapper {

    @Override
    public MedicineIngredientResponse toResponse(MedicineIngredient entity) {
        if ( entity == null ) {
            return null;
        }

        UUID medicineId = null;
        UUID id = null;
        UUID tenantId = null;
        String ingredientName = null;
        String amount = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        medicineId = entityMedicineId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        ingredientName = entity.getIngredientName();
        amount = entity.getAmount();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        MedicineIngredientResponse medicineIngredientResponse = new MedicineIngredientResponse( id, tenantId, medicineId, ingredientName, amount, createdAt, updatedAt, version );

        return medicineIngredientResponse;
    }

    @Override
    public MedicineIngredient toEntity(MedicineIngredientRequest request) {
        if ( request == null ) {
            return null;
        }

        MedicineIngredient medicineIngredient = new MedicineIngredient();

        medicineIngredient.setIngredientName( request.ingredientName() );
        medicineIngredient.setAmount( request.amount() );

        return medicineIngredient;
    }

    @Override
    public void update(MedicineIngredientRequest request, MedicineIngredient entity) {
        if ( request == null ) {
            return;
        }

        entity.setIngredientName( request.ingredientName() );
        entity.setAmount( request.amount() );
    }

    private UUID entityMedicineId(MedicineIngredient medicineIngredient) {
        Medicine medicine = medicineIngredient.getMedicine();
        if ( medicine == null ) {
            return null;
        }
        return medicine.getId();
    }
}
