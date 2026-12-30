package com.bebone.supplier;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SupplierRepository extends JpaRepository<Supplier, Long>, JpaSpecificationExecutor<Supplier> {
    boolean existsBySupplierCodeIgnoreCase(String supplierCode);
    boolean existsByBusinessIdentifierIgnoreCase(String businessIdentifier);
    boolean existsByBusinessIdentifierIgnoreCaseAndIdNot(String businessIdentifier, Long id);
}
