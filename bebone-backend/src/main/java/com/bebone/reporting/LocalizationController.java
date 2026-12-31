package com.bebone.reporting;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/config")
@Tag(name = "Localization", description = "Configurable currency, timezone and date settings (NFR-LOC-01)")
public class LocalizationController {
    private final LocalizationProperties properties;

    public LocalizationController(LocalizationProperties properties) { this.properties = properties; }

    @GetMapping("/localization")
    @Operation(summary = "Get configured business timezone, currency, date format and locale")
    public Map<String, String> localization() {
        return Map.of(
                "timezone", properties.getTimezone(),
                "currency", properties.getCurrency(),
                "dateFormat", properties.getDateFormat(),
                "locale", properties.getLocale(),
                "storageTimezone", "UTC");
    }
}
