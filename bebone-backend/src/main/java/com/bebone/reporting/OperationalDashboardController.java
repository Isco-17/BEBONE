package com.bebone.reporting;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Operational Dashboard", description = "Role-appropriate operational dashboard with M1 KPIs; operational totals are non-statutory")
public class OperationalDashboardController {
    private final OperationalDashboardService service;
    private final com.bebone.reporting.finance.FinanceReportingService financeReports;

    public OperationalDashboardController(OperationalDashboardService service,
                                          com.bebone.reporting.finance.FinanceReportingService financeReports) {
        this.service = service;
        this.financeReports = financeReports;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Role-appropriate operational dashboard; filters by from, to, warehouseId")
    public ResponseEntity<OperationalDashboardDtos.DashboardResponse> dashboard(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long warehouseId) {
        return ResponseEntity.ok()
                .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                .body(service.dashboard(from, to, warehouseId));
    }

    @GetMapping("/dashboard/finance")
    @Operation(summary = "M8 finance/management dashboard KPIs with explicit definitions and scope")
    public ResponseEntity<com.bebone.reporting.finance.FinanceReportDtos.DashboardResponse> financeDashboard(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long warehouseId) {
        return ResponseEntity.ok()
                .header("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS")
                .body(financeReports.dashboard(from, to, warehouseId));
    }
}
