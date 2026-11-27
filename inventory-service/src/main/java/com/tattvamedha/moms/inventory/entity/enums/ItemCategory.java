package com.tattvamedha.moms.inventory.entity.enums;

/** Item category. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ItemCategory {
    CONSUMABLE,
    SURGICAL,
    LINEN,
    STATIONERY,
    HOUSEKEEPING,
    REAGENT,
    IMPLANT,
    EQUIPMENT_SPARE,
    OTHER
}
