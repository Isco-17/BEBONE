package com.bebone.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductUomConversionRepository extends JpaRepository<ProductUomConversion, Long> {
    List<ProductUomConversion> findByProductIdAndFromUomIdAndToUomIdAndActiveTrueOrderByEffectiveFromDesc(
            Long productId, Long fromUomId, Long toUomId);
}
