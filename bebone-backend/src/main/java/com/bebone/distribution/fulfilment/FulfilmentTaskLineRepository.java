package com.bebone.distribution.fulfilment;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FulfilmentTaskLineRepository extends JpaRepository<FulfilmentTaskLine, Long> {
    List<FulfilmentTaskLine> findByTask_Id(Long taskId);
}
