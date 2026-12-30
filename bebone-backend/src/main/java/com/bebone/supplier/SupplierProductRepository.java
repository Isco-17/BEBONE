package com.bebone.supplier;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupplierProductRepository extends JpaRepository<SupplierProduct, Long> {
    List<SupplierProduct> findBySupplierIdOrderByProductId(Long supplierId);
    Optional<SupplierProduct> findBySupplierIdAndProductId(Long supplierId, Long productId);
    boolean existsBySupplierIdAndProductId(Long supplierId, Long productId);
    boolean existsBySupplierIdAndSupplierProductCodeIgnoreCase(Long supplierId, String supplierProductCode);
}
