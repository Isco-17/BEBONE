package com.bebone.realtime;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface DomainEventRepository extends JpaRepository<DomainEvent, Long> {
    @Query("""
            select e from DomainEvent e
            where e.id > :afterId
              and (:warehouseId is null or e.warehouseId = :warehouseId or e.warehouseId is null)
            order by e.id asc
            """)
    List<DomainEvent> findAfter(@Param("afterId") long afterId,
                                @Param("warehouseId") Long warehouseId,
                                Pageable pageable);
}
