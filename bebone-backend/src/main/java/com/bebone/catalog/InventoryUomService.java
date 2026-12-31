package com.bebone.catalog;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.NotFoundException;
import com.bebone.common.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional
public class InventoryUomService {
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final ProductUomConversionRepository conversions;
    private final AuditService auditService;

    public InventoryUomService(ProductRepository products, UnitOfMeasureRepository units,
                               ProductUomConversionRepository conversions, AuditService auditService) {
        this.products = products;
        this.units = units;
        this.conversions = conversions;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public BigDecimal toBaseQuantity(Long productId, Long uomId, BigDecimal quantity) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Quantity must not be negative");
        }
        Product product = products.findById(productId).orElseThrow(() -> new NotFoundException("Product not found"));
        UnitOfMeasure base = units.findById(product.getBaseUomId())
                .orElseThrow(() -> new NotFoundException("Product base unit of measure not found"));
        UnitOfMeasure source = uomId == null || Objects.equals(uomId, base.getId())
                ? base
                : units.findById(uomId).orElseThrow(() -> new NotFoundException("Unit of measure not found"));
        if (!base.isActive() || !source.isActive()) {
            throw new IllegalArgumentException("Unit of measure is inactive and cannot be used for new transactions");
        }
        requireMatchingDimension(base, source);
        if (Objects.equals(source.getId(), base.getId())) return quantity;

        List<ProductUomConversion> productRules = conversions
                .findByProductIdAndFromUomIdAndToUomIdAndActiveTrueOrderByEffectiveFromDesc(
                        productId, source.getId(), base.getId());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        BigDecimal factor = productRules.stream()
                .filter(c -> !c.getEffectiveFrom().isAfter(now))
                .map(ProductUomConversion::getFactor)
                .findFirst()
                .orElseGet(() -> source.getConversionFactorToBase().divide(
                        base.getConversionFactorToBase(), 8, RoundingMode.HALF_UP));
        return quantity.multiply(factor).setScale(4, RoundingMode.HALF_UP);
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public UomConversionResponse create(Long productId, UomConversionRequest request) {
        if (!products.existsById(productId)) throw new NotFoundException("Product not found");
        UnitOfMeasure from = units.findById(request.fromUomId())
                .orElseThrow(() -> new NotFoundException("Source unit of measure not found"));
        UnitOfMeasure to = units.findById(request.toUomId())
                .orElseThrow(() -> new NotFoundException("Target unit of measure not found"));
        if (Objects.equals(from.getId(), to.getId())) {
            throw new IllegalArgumentException("Source and target units of measure must differ");
        }
        requireMatchingDimension(from, to);
        ProductUomConversion conversion = conversions.saveAndFlush(new ProductUomConversion(
                productId, from.getId(), to.getId(), request.factor(), request.effectiveFrom()));
        auditService.record("PRODUCT_UOM_CONVERSION_CREATED", "PRODUCT_UOM_CONVERSION",
                String.valueOf(conversion.getId()), "Product UOM conversion created", Map.of(
                        "productId", productId, "fromUomId", from.getId(),
                        "toUomId", to.getId(), "factor", conversion.getFactor().toPlainString()));
        return UomConversionResponse.from(conversion, from.getCode(), to.getCode());
    }

    @PreAuthorize("@permissions.has('catalog:read')")
    @Transactional(readOnly = true)
    public PageResponse<UomConversionResponse> list(Long productId, Pageable pageable) {
        if (!products.existsById(productId)) throw new NotFoundException("Product not found");
        var items = conversions.findAll().stream()
                .filter(c -> c.getProductId().equals(productId))
                .sorted(java.util.Comparator.comparing(ProductUomConversion::getEffectiveFrom).reversed()
                        .thenComparing(ProductUomConversion::getId))
                .map(c -> UomConversionResponse.from(c,
                        units.findById(c.getFromUomId()).map(UnitOfMeasure::getCode).orElse(null),
                        units.findById(c.getToUomId()).map(UnitOfMeasure::getCode).orElse(null)))
                .toList();
        int start = (int) Math.min(pageable.getOffset(), items.size());
        int end = Math.min(start + pageable.getPageSize(), items.size());
        return new PageResponse<>(items.subList(start, end), pageable.getPageNumber(),
                pageable.getPageSize(), items.size(),
                (int) Math.ceil((double) items.size() / Math.max(1, pageable.getPageSize())));
    }

    @PreAuthorize("@permissions.has('catalog:write')")
    public void deactivate(Long productId, Long conversionId) {
        ProductUomConversion conversion = conversions.findById(conversionId)
                .orElseThrow(() -> new NotFoundException("Product UOM conversion not found"));
        if (!conversion.getProductId().equals(productId)) {
            throw new NotFoundException("Product UOM conversion not found");
        }
        conversion.deactivate();
        auditService.record("PRODUCT_UOM_CONVERSION_DEACTIVATED", "PRODUCT_UOM_CONVERSION",
                String.valueOf(conversionId), "Product UOM conversion deactivated", Map.of(
                        "productId", productId));
    }

    private void requireMatchingDimension(UnitOfMeasure left, UnitOfMeasure right) {
        if (left.getDimension() != null && !left.getDimension().isBlank()
                && right.getDimension() != null && !right.getDimension().isBlank()
                && !left.getDimension().equalsIgnoreCase(right.getDimension())) {
            throw new ConflictException("Unit of measure dimension does not match the product base unit");
        }
    }

    public record UomConversionRequest(
            @jakarta.validation.constraints.NotNull Long fromUomId,
            @jakarta.validation.constraints.NotNull Long toUomId,
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.DecimalMin(value = "0.000001") BigDecimal factor,
            OffsetDateTime effectiveFrom
    ) {}

    public record UomConversionResponse(
            Long id, Long productId, Long fromUomId, String fromUomCode,
            Long toUomId, String toUomCode, BigDecimal factor,
            OffsetDateTime effectiveFrom, boolean active
    ) {
        public static UomConversionResponse from(ProductUomConversion c, String fromCode, String toCode) {
            return new UomConversionResponse(c.getId(), c.getProductId(), c.getFromUomId(), fromCode,
                    c.getToUomId(), toCode, c.getFactor(), c.getEffectiveFrom(), c.isActive());
        }
    }
}
