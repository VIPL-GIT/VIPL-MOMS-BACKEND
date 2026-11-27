package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.LedgerEntryResponse;

import com.tattvamedha.moms.billing.entity.LedgerEntry;
import org.mapstruct.*;

/** MapStruct mapper for Ledger entry. */
@Mapper(config = PlatformMapperConfig.class)
public interface LedgerEntryMapper {

    
    LedgerEntryResponse toResponse(LedgerEntry entity);
}
