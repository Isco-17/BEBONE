package com.bebone.reporting;

import java.util.List;
import java.util.Map;

public final class OperationalDashboardDtos {
    private OperationalDashboardDtos() {}

    public record DashboardResponse(
            String generatedAt,
            String timezone,
            String currency,
            String dateFormat,
            String locale,
            boolean nonStatutory,
            String financeBoundaryLabel,
            java.time.LocalDate from,
            java.time.LocalDate to,
            List<Long> warehouseScope,
            List<String> permissions,
            Map<String, Object> kpis,
            Map<String, Object> sections
    ) {}
}
