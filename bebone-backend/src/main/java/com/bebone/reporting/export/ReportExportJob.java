package com.bebone.reporting.export;

import com.bebone.users.User;
import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "report_export_jobs")
public class ReportExportJob {
    public enum Status { PENDING, PROCESSING, COMPLETED, FAILED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "report_name", nullable = false, length = 120)
    private String reportName;
    @Column(nullable = false, length = 10)
    private String format;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private User requestedBy;
    @Column(name = "requested_at", nullable = false)
    private OffsetDateTime requestedAt;
    @Column(name = "started_at")
    private OffsetDateTime startedAt;
    @Column(name = "completed_at")
    private OffsetDateTime completedAt;
    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;
    @Column(name = "filters_json", columnDefinition = "TEXT")
    private String filtersJson;
    @Column(name = "file_name", length = 255)
    private String fileName;
    @Column(name = "content_type", length = 120)
    private String contentType;
    @Column(name = "file_bytes")
    private byte[] fileBytes;
    @Column(name = "row_count")
    private Integer rowCount;
    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    protected ReportExportJob() {}

    public ReportExportJob(String reportName, String format, User requestedBy, String filtersJson) {
        this.reportName = reportName;
        this.format = format;
        this.requestedBy = requestedBy;
        this.filtersJson = filtersJson;
        this.status = Status.PENDING;
        this.requestedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public void markProcessing() {
        this.status = Status.PROCESSING;
        this.startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        this.errorMessage = null;
    }

    public void complete(String fileName, String contentType, byte[] fileBytes, int rowCount, OffsetDateTime expiresAt) {
        this.status = Status.COMPLETED;
        this.fileName = fileName;
        this.contentType = contentType;
        this.fileBytes = fileBytes;
        this.rowCount = rowCount;
        this.completedAt = OffsetDateTime.now(ZoneOffset.UTC);
        this.expiresAt = expiresAt;
        this.errorMessage = null;
    }

    public void fail(String message) {
        this.status = Status.FAILED;
        this.errorMessage = message == null ? "Export failed" : message.substring(0, Math.min(1000, message.length()));
        this.completedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getReportName() { return reportName; }
    public String getFormat() { return format; }
    public Status getStatus() { return status; }
    public User getRequestedBy() { return requestedBy; }
    public OffsetDateTime getRequestedAt() { return requestedAt; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public OffsetDateTime getCompletedAt() { return completedAt; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public String getFiltersJson() { return filtersJson; }
    public String getFileName() { return fileName; }
    public String getContentType() { return contentType; }
    public byte[] getFileBytes() { return fileBytes; }
    public Integer getRowCount() { return rowCount; }
    public String getErrorMessage() { return errorMessage; }
}
