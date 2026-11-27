package com.tattvamedha.moms.radiology.entity.enums;

/** Imaging modality. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum Modality {
    XRAY,
    CT,
    MRI,
    ULTRASOUND,
    MAMMOGRAPHY,
    FLUOROSCOPY,
    DEXA,
    PET_CT,
    OTHER
}
