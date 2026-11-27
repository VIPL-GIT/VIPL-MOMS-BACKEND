package com.tattvamedha.moms.medicine.service.impl;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.medicine.dto.request.MedicineIngredientRequest;

import com.tattvamedha.moms.medicine.dto.response.MedicineIngredientResponse;
import com.tattvamedha.moms.medicine.entity.MedicineIngredient;

import com.tattvamedha.moms.medicine.mapper.MedicineIngredientMapper;
import com.tattvamedha.moms.medicine.repository.MedicineIngredientRepository;
import com.tattvamedha.moms.medicine.repository.MedicineRepository;
import com.tattvamedha.moms.medicine.service.MedicineIngredientService;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MedicineIngredientServiceImpl implements MedicineIngredientService {

    private static final Set<String> SORTABLE = Set.of("ingredientName", "createdAt");

    private final MedicineIngredientRepository repository;
    private final com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final MedicineRepository medicineRepository;
    private final MedicineIngredientMapper mapper;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public MedicineIngredientResponse create(MedicineIngredientRequest request) {
        UUID tenantId = scopes.tenantScope();
        log.info("Creating medicine ingredient");

        MedicineIngredient entity = mapper.toEntity(request);
        entity.setTenantId(tenantId);
        entity.setMedicine(medicineRepository.findByIdAndTenantId(request.medicineId(), tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine")));
        repository.save(entity);
        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "MEDICINE_INGREDIENT_CREATED", "MedicineIngredient", entity.getId(), null, "Created");
        log.info("Medicine ingredient created id={}", entity.getId());
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public MedicineIngredientResponse get(UUID id) {
        UUID tenantId = scopes.tenantScope();
        return repository.findByIdAndTenantId(id, tenantId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine ingredient"));
    }

    @Override
    @Transactional
    public MedicineIngredientResponse update(UUID id, MedicineIngredientRequest request) {
        UUID tenantId = scopes.tenantScope();
        MedicineIngredient entity = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine ingredient"));

        mapper.update(request, entity);

        audit.record(tenantId, null, AuditCategory.DATA_CHANGE, "MEDICINE_INGREDIENT_UPDATED", "MedicineIngredient", id, null, "Updated");
        log.info("Medicine ingredient updated id={}", id);
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MedicineIngredientResponse> list(UUID medicineId, String q, int page, int size, String sort) {
        UUID tenantId = scopes.tenantScope();
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "ingredientName,asc");
        var spec = Specs.<MedicineIngredient>all(Specs.tenant(tenantId), Specs.eq("medicine.id", medicineId), null);
        return PageResponse.of(repository.findAll(spec, pageable), mapper::toResponse);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void delete(UUID id) {
        UUID tenantId = scopes.tenantScope();
        UUID hospitalId = null;
        log.info("Permanent deletion requested type=medicine ingredient id={}", id);
        MedicineIngredient entity = repository.lockForDelete(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Medicine ingredient"));
        repository.delete(entity);
        repository.flush();
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "MEDICINE_INGREDIENT_DELETED", "MedicineIngredient", id, null, "Permanently deleted");
        deletionGuard.afterCommit("medicine ingredient", id, () -> "tenantId=" + tenantId);
    }
}
