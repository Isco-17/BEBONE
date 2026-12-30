package com.bebone.sales.customer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CustomerRepository extends JpaRepository<Customer, Long>, JpaSpecificationExecutor<Customer> {
    boolean existsByCustomerCodeIgnoreCase(String customerCode);
    boolean existsByTaxIdentifierIgnoreCase(String taxIdentifier);
    boolean existsByTaxIdentifierIgnoreCaseAndIdNot(String taxIdentifier, Long id);
}
