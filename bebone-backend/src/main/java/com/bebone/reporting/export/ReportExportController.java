package com.bebone.reporting.export;

import com.bebone.audit.AuditService;
import com.bebone.common.ConflictException;
import com.bebone.common.ForbiddenException;
import com.bebone.common.NotFoundException;
import com.bebone.reporting.ReportExportService;
import com.bebone.security.BeboneUserDetails;
import com.bebone.security.PermissionGuard;
import com.bebone.users.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports/exports")
@Tag(name = "Report Exports", description = "Controlled report export jobs (CSV/XLSX) with audit and scoped download")
public class ReportExportController {
    private final ReportExportJobRepository jobs;
    private final ReportExportService exporter;
    private final PermissionGuard permissions;
    private final UserRepository users;
    private final AuditService audit;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public ReportExportController(ReportExportJobRepository jobs, ReportExportService exporter,
                                  PermissionGuard permissions,
                                  UserRepository users, AuditService audit,
                                  com.fasterxml.jackson.databind.ObjectMapper mapper) {
        this.jobs = jobs; this.exporter = exporter; this.permissions = permissions;
        this.users = users; this.audit = audit; this.mapper = mapper;
    }

    public record ExportRequest(@NotBlank String reportName, @NotBlank String format, Map<String, Object> filters) {}
    public record ExportJobResponse(Long id, String reportName, String format, String status,
                                    OffsetDateTime requestedAt, OffsetDateTime completedAt, OffsetDateTime expiresAt,
                                    Integer rowCount, String fileName, String downloadPath, String message) {}

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Create an authorised export job for a supported report")
    public ExportJobResponse create(@Valid @RequestBody ExportRequest request) throws Exception {
        String format = request.format().toLowerCase();
        if (!exporter.isExport(format)) throw new IllegalArgumentException("format must be csv or xlsx");
        validateReportName(request.reportName());
        var principal = (BeboneUserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        var user = users.findById(principal.userId()).orElseThrow();
        ReportExportJob job = jobs.save(new ReportExportJob(request.reportName(), format, user,
                mapper.writeValueAsString(request.filters() == null ? Map.of() : request.filters())));
        audit.record("REPORT_EXPORT_REQUESTED", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), "Report export requested",
                Map.of("reportName", request.reportName(), "format", format, "filters", request.filters() == null ? Map.of() : request.filters()));
        return toResponse(job, "Export queued");
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List my export jobs")
    public List<ExportJobResponse> mine() {
        var principal = (BeboneUserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return jobs.findTop50ByRequestedBy_IdOrderByRequestedAtDesc(principal.userId()).stream()
                .map(j -> toResponse(j, null)).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get export job status")
    public ExportJobResponse get(@PathVariable Long id) { return toResponse(requireOwned(id), null); }

    @GetMapping("/{id}/download")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Download a completed export job")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        ReportExportJob job = requireOwned(id);
        if (job.getStatus() != ReportExportJob.Status.COMPLETED || job.getFileBytes() == null)
            throw new ConflictException("Export job is not downloadable");
        if (job.getExpiresAt() != null && job.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC)))
            throw new ForbiddenException("Export has expired");
        audit.record("REPORT_EXPORT_DOWNLOADED", "REPORT_EXPORT_JOB", String.valueOf(job.getId()), "Export downloaded",
                Map.of("reportName", job.getReportName(), "format", job.getFormat()));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + job.getFileName() + "\"")
                .contentType(MediaType.parseMediaType(job.getContentType()))
                .body(job.getFileBytes());
    }

    private void validateReportName(String name) {
        switch (name) {
            case "sales-summary", "sales-by-product", "procurement-summary", "inventory-position",
                 "inventory-valuation", "returns-summary", "distribution-summary" -> { }
            default -> throw new IllegalArgumentException("Unsupported reportName for export: " + name);
        }
    }

    private ReportExportJob requireOwned(Long id) {
        ReportExportJob job = jobs.findById(id).orElseThrow(() -> new NotFoundException("Export job not found"));
        var principal = (BeboneUserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        boolean owner = job.getRequestedBy().getId().equals(principal.userId());
        boolean privileged = permissions.hasGlobalScope() && (permissions.has("audit:read") || permissions.has("finance:read"));
        if (!owner && !privileged) throw new ForbiddenException("Export job is outside your scope");
        return job;
    }

    private ExportJobResponse toResponse(ReportExportJob job, String message) {
        String download = job.getStatus() == ReportExportJob.Status.COMPLETED && job.getFileBytes() != null
                ? "/api/v1/reports/exports/" + job.getId() + "/download" : null;
        return new ExportJobResponse(job.getId(), job.getReportName(), job.getFormat(),
                job.getStatus().name(), job.getRequestedAt(), job.getCompletedAt(), job.getExpiresAt(),
                job.getRowCount(), job.getFileName(), download, message == null ? job.getErrorMessage() : message);
    }
}
