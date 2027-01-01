package com.bebone.reporting.export;

import com.bebone.audit.AuditService;
import com.bebone.reporting.ReportExportService;
import com.bebone.reporting.finance.FinanceReportingService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import com.bebone.realtime.DomainEventService;

@Service
public class ReportExportWorker {
    private static final Logger log = LoggerFactory.getLogger(ReportExportWorker.class);
    private final ReportExportJobRepository jobs;
    private final ReportExportService exporter;
    private final FinanceReportingService reports;
    private final AuditService audit;
    private final ObjectMapper mapper;

    private final DomainEventService domainEvents;

    public ReportExportWorker(ReportExportJobRepository jobs, ReportExportService exporter,
                              FinanceReportingService reports, AuditService audit, ObjectMapper mapper,
                              DomainEventService domainEvents) {
        this.jobs = jobs; this.exporter = exporter; this.reports = reports; this.audit = audit; this.mapper = mapper;
        this.domainEvents = domainEvents;
    }

    @Scheduled(fixedDelayString = "${bebone.exports.poll-interval-ms:2000}")
    public void poll() {
        for (Long id : jobs.findPendingIds().stream().limit(5).toList()) {
            try {
                process(id);
            } catch (Exception ex) {
                log.error("Export job {} failed unexpectedly: {}", id, ex.getMessage());
            }
        }
    }

    @Scheduled(fixedDelayString = "${bebone.exports.cleanup-interval-ms:300000}")
    @Transactional
    public void cleanupExpired() {
        List<Long> expired = jobs.findExpiredIds(OffsetDateTime.now(ZoneOffset.UTC));
        for (Long id : expired) {
            jobs.findById(id).ifPresent(job -> {
                job.fail("Expired");
                jobs.save(job);
            });
        }
    }

    @Transactional
    public void process(Long id) throws Exception {
        ReportExportJob job = jobs.findById(id).orElse(null);
        if (job == null || job.getStatus() != ReportExportJob.Status.PENDING) return;
        job.markProcessing();
        jobs.saveAndFlush(job);
        try {
            Map<String, Object> filters = job.getFiltersJson() == null || job.getFiltersJson().isBlank()
                    ? Map.of() : mapper.readValue(job.getFiltersJson(), new TypeReference<>() {});
            List<?> rows = generate(job.getReportName(), filters);
            ReportExportService.ReportTable table = exporter.tableFromItems(job.getReportName(), rows);
            byte[] content = exporter.render(job.getFormat(), job.getReportName(), table);
            String filename = job.getReportName() + "." + job.getFormat();
            String contentType = "xlsx".equals(job.getFormat())
                    ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "text/csv;charset=UTF-8";
            job.complete(filename, contentType, content, rows.size(), OffsetDateTime.now(ZoneOffset.UTC).plusHours(24));
            jobs.save(job);
            audit.record("REPORT_EXPORT", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), "Report export completed",
                    Map.of("reportName", job.getReportName(), "format", job.getFormat(), "rowCount", rows.size()));
            domainEvents.publish("REPORT_EXPORT_COMPLETED", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), null,
                    "Report export completed", Map.of("reportName", job.getReportName(), "format", job.getFormat(), "rowCount", rows.size()));
        } catch (Exception ex) {
            job.fail(ex.getMessage());
            jobs.save(job);
            audit.record("REPORT_EXPORT_FAILED", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), "Report export failed",
                    Map.of("reportName", job.getReportName(), "format", job.getFormat(), "error", String.valueOf(ex.getMessage())));
            domainEvents.publish("REPORT_EXPORT_FAILED", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), null,
                    "Report export failed", Map.of("reportName", job.getReportName(), "format", job.getFormat()));
        }
    }

    private List<?> generate(String name, Map<String, Object> f) {
        LocalDate from = date(f.get("from")); LocalDate to = date(f.get("to"));
        Long warehouseId = num(f.get("warehouseId")); Long productId = num(f.get("productId"));
        Long customerId = num(f.get("customerId")); Long supplierId = num(f.get("supplierId"));
        String status = f.get("status") == null ? null : String.valueOf(f.get("status"));
        return switch (name) {
            case "sales-summary" -> reports.salesSummary(from, to, customerId, productId, warehouseId, status).rows();
            case "sales-by-product" -> reports.salesByProduct(from, to, productId, warehouseId, status).rows();
            case "procurement-summary" -> reports.procurementSummary(from, to, supplierId, warehouseId, status).rows();
            case "inventory-position" -> reports.inventoryPosition(warehouseId, productId, to).rows();
            case "inventory-valuation" -> reports.inventoryValuation(warehouseId, productId, to).rows();
            case "returns-summary" -> reports.returnsSummary(from, to, warehouseId).rows();
            case "distribution-summary" -> reports.distributionSummary(from, to, warehouseId).rows();
            default -> throw new IllegalArgumentException("Unsupported reportName for export: " + name);
        };
    }

    private static LocalDate date(Object v) { return v == null || String.valueOf(v).isBlank() ? null : LocalDate.parse(String.valueOf(v)); }
    private static Long num(Object v) { return v == null || String.valueOf(v).isBlank() ? null : Long.valueOf(String.valueOf(v)); }
}
