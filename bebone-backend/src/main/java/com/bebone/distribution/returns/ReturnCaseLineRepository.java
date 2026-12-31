package com.bebone.distribution.returns;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReturnCaseLineRepository extends JpaRepository<ReturnCaseLine, Long> {
    List<ReturnCaseLine> findByReturnCase_Id(Long returnCaseId);
}
