package com.bebone.reporting;

import com.bebone.audit.AuditService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportExportService {
    public static final String NON_STATUTORY_LABEL =
            "Operational totals are non-statutory and are not reconciled to an accounting system";

    private final AuditService audit;
    private final ObjectMapper mapper;

    public ReportExportService(AuditService audit, ObjectMapper mapper) {
        this.audit = audit;
        this.mapper = mapper;
    }

    public record ReportTable(String filename, List<String> headers, List<List<String>> rows) {}

    public static Map<String, Object> nullSafeMap(Object... keyValues) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) result.put((String) keyValues[i], keyValues[i + 1]);
        }
        return result;
    }

    public boolean isExport(String format) {
        return "csv".equalsIgnoreCase(format) || "xlsx".equalsIgnoreCase(format);
    }

    public ReportTable tableFromItems(String filename, List<?> items) {
        List<String> headers = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        for (Object item : items) {
            JsonNode node = mapper.valueToTree(item);
            if (headers.isEmpty() && node.isObject()) {
                node.fieldNames().forEachRemaining(headers::add);
            }
            List<String> row = new ArrayList<>();
            if (node.isObject()) {
                for (String header : headers) {
                    JsonNode value = node.get(header);
                    row.add(value == null || value.isNull() ? "" : value.isValueNode() ? value.asText() : value.toString());
                }
            }
            rows.add(row);
        }
        return new ReportTable(filename, headers, rows);
    }

    public byte[] render(String format, String reportName, ReportTable table) {
        if (!isExport(format)) {
            throw new IllegalArgumentException("Unsupported report format: " + format);
        }
        return "xlsx".equalsIgnoreCase(format) ? writeXlsx(reportName, table) : writeCsv(table);
    }

    public ResponseEntity<byte[]> export(String format, String reportName, ReportTable table,
                                         Map<String, Object> auditSummary) {
        boolean xlsx = "xlsx".equalsIgnoreCase(format);
        byte[] content = render(format, reportName, table);
        MediaType type = xlsx
                ? MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                : MediaType.parseMediaType("text/csv;charset=UTF-8");
        String filename = table.filename().endsWith("." + format.toLowerCase())
                ? table.filename() : table.filename() + "." + format.toLowerCase();
        Map<String, Object> details = new LinkedHashMap<>();
        if (auditSummary != null) details.putAll(auditSummary);
        details.put("format", format.toLowerCase());
        details.put("rowCount", table.rows().size());
        audit.record("REPORT_EXPORT", "REPORT", reportName, "Exported " + reportName, details);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(type)
                .body(content);
    }

    private byte[] writeCsv(ReportTable table) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, table.headers());
        table.rows().forEach(row -> appendRow(sb, row));
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void appendRow(StringBuilder sb, List<String> fields) {
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) sb.append(',');
            String value = fields.get(i) == null ? "" : fields.get(i);
            sb.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        sb.append("\r\n");
    }

    private byte[] writeXlsx(String reportName, ReportTable table) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(reportName == null ? "Report" : reportName);
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            Row header = sheet.createRow(0);
            for (int i = 0; i < table.headers().size(); i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(table.headers().get(i));
                cell.setCellStyle(headerStyle);
            }
            int rowIndex = 1;
            for (List<String> values : table.rows()) {
                Row row = sheet.createRow(rowIndex++);
                for (int i = 0; i < values.size(); i++) {
                    String value = values.get(i);
                    if (value != null) row.createCell(i).setCellValue(value);
                }
            }
            for (int i = 0; i < table.headers().size(); i++) {
                sheet.autoSizeColumn(i);
                sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i), 30 * 256));
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to generate XLSX report", ex);
        }
    }
}
