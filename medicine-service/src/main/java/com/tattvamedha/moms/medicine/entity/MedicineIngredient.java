package com.tattvamedha.moms.medicine.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


/** Composition line (active ingredient and amount) used for allergy and duplicate-therapy checks. */
@Getter
@Setter
@Entity
@Table(name = "medicine_ingredients")
public class MedicineIngredient extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medicine_id", nullable = false, updatable = false)
    private Medicine medicine;

    @Column(name = "ingredient_name", nullable = false, length = 200)
    private String ingredientName;

    @Column(name = "amount", length = 60)
    private String amount;
}
