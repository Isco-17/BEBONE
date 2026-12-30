package com.bebone.procurement.common;

import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRepository;
import com.bebone.catalog.UnitOfMeasure;
import com.bebone.catalog.UnitOfMeasureRepository;
import com.bebone.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

@Service
public class ProcurementQuantityService {
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;

    public ProcurementQuantityService(ProductRepository products, UnitOfMeasureRepository units) {
        this.products = products;
        this.units = units;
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
        if (base.getDimension() != null && !base.getDimension().isBlank()
                && source.getDimension() != null && !source.getDimension().isBlank()
                && !base.getDimension().equalsIgnoreCase(source.getDimension())) {
            throw new IllegalArgumentException("Unit of measure dimension does not match the product base unit");
        }
        return quantity.multiply(source.getConversionFactorToBase())
                .divide(base.getConversionFactorToBase(), 4, RoundingMode.HALF_UP);
    }
}
