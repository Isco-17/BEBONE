package com.bebone.distribution.returns;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ReturnCaseRepository extends JpaRepository<ReturnCase, Long>, JpaSpecificationExecutor<ReturnCase> {
    boolean existsByReturnNumber(String returnNumber);
}
