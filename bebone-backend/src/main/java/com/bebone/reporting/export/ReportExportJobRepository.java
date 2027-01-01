package com.bebone.reporting.export;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.OffsetDateTime;
import java.util.List;

public interface ReportExportJobRepository extends JpaRepository<ReportExportJob, Long> {
    List<ReportExportJob> findTop50ByRequestedBy_IdOrderByRequestedAtDesc(Long userId);

    @Query("select j.id from ReportExportJob j where j.status = com.bebone.reporting.export.ReportExportJob$Status.PENDING order by j.requestedAt asc")
    List<Long> findPendingIds();

    @Query("select j.id from ReportExportJob j where j.expiresAt is not null and j.expiresAt < :cutoff and j.fileBytes is not null")
    List<Long> findExpiredIds(OffsetDateTime cutoff);
}
