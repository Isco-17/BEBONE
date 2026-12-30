package com.bebone.catalog;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@Transactional
public class UnitOfMeasureService {
    private final UnitOfMeasureRepository units;
    private final ProductRepository products;
    private final AuditService auditService;

    public UnitOfMeasureService(UnitOfMeasureRepository units, ProductRepository products, AuditService auditService) {
        this.units = units;
        this.products = products;
        this.auditService = auditService;
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public PageResponse<UnitOfMeasureDtos.UnitResponse> list(String q, Pageable pageable) {
        Page<UnitOfMeasure> page = (q == null || q.isBlank())
                ? units.findAll(pageable)
                : units.findByCodeContainingIgnoreCaseOrNameContainingIgnoreCase(q, q, pageable);
        return PageResponse.of(page.map(UnitOfMeasureDtos.UnitResponse::from));
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public UnitOfMeasureDtos.UnitResponse get(Long id) {
        return UnitOfMeasureDtos.UnitResponse.from(require(id));
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public UnitOfMeasureDtos.UnitResponse create(UnitOfMeasureDtos.CreateUnitRequest request) {
        String code = request.code().trim().toUpperCase();
        if (units.existsByCodeIgnoreCase(code)) throw new ConflictException("Unit of measure code already exists");
        UnitOfMeasure saved = units.save(new UnitOfMeasure(code, request.name().trim(), request.dimension(),
                request.conversionFactorToBase()));
        auditService.record("UNIT_CREATED", "UNIT_OF_MEASURE", String.valueOf(saved.getId()),
                "Unit of measure created", Map.of("code", code));
        return UnitOfMeasureDtos.UnitResponse.from(saved);
    }

    @PreAuthorize("@permissions.has('catalog:manage')")
    public UnitOfMeasureDtos.UnitResponse update(Long id, UnitOfMeasureDtos.UpdateUnitRequest request) {
        UnitOfMeasure unit = require(id);
        unit.update(request.name().trim(), request.dimension(), request.conversionFactorToBase());
        auditService.record("UNIT_UPDATED", "UNIT_OF_MEASURE", String.valueOf(id),
                "Unit of measure updated", Map.of("code", unit.getCode()));
        return UnitOfMeasureDtos.UnitResponse.from(unit);
    }

    private UnitOfMeasure require(Long id) {
        return units.findById(id).orElseThrow(() -> new NotFoundException("Unit of measure not found"));
    }
}
