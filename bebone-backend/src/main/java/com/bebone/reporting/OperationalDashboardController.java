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

    public OperationalDashboardController(OperationalDashboardService service) {
        this.service = service;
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
}
