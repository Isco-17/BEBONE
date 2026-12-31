package com.bebone;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class M2RequirementsIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String salesOfficer, String salesManager, String financeOfficer,
                       String auditor, Long loc, Long wh, Long product, Long uom,
                       Long customerId, Long priceListId, long approvedOrderId, BigDecimal orderTotal) {}

    private Env setup() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String admin = createAdminAndLogin("m2adm" + s);
        Long loc = createLocation(admin, "L21" + s);
        Long wh = createWarehouse(admin, loc, "W21" + s, "M2 WH");
        Long cat = createCategory(admin, "C21" + s);
        Long uom = createUnit(admin, "U21" + s);
        Long product = createProduct(admin, "SKU21" + s, cat, uom);

        createUser("m2soff" + s, "SalesPass123!", "SALES_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("m2smgr" + s, "MgrPass12345!", "SALES_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m2fin" + s, "FinPass12345!", "FINANCE_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m2aud" + s, "AuditPass123!", "AUDITOR",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        String salesOfficer = login("m2soff" + s, "SalesPass123!");
        String salesManager = login("m2smgr" + s, "MgrPass12345!");
        String financeOfficer = login("m2fin" + s, "FinPass12345!");
        String auditor = login("m2aud" + s, "AuditPass123!");

        MvcResult custRes = mvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + salesOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("customerCode", "M2C" + s, "name", "M2 Buyer",
                                "customerType", "BUSINESS", "contactPerson", "Jane",
                                "phone", "+256700111222", "email", "m2@example.test",
                                "address", "Lira, Uganda", "taxIdentifier", "TIN-M2-" + s))))
                .andExpect(status().isCreated()).andReturn();
        Long customerId = tree(custRes).get("id").asLong();

        MvcResult plRes = mvc.perform(post("/api/v1/price-lists")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "M2PL" + s, "name", "M2 Price List",
                                "currencyCode", "UGX", "validFrom", "2026-01-01", "validTo", "2027-12-31"))))
                .andExpect(status().isCreated()).andReturn();
        Long priceListId = tree(plRes).get("id").asLong();
        mvc.perform(post("/api/v1/price-lists/" + priceListId + "/items")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "unitPrice", 5000, "validFrom", "2026-01-01"))))
                .andExpect(status().isCreated());

        createUser("m2inv" + s, "InvPass12345!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        Long invId = users.findByUsernameIgnoreCase("m2inv" + s).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                invId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());
        String invToken = login("m2inv" + s, "InvPass12345!");
        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + invToken)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "warehouseId", wh,
                                "quantity", new BigDecimal("100"), "sourceReference", "M2-SEED",
                                "reason", "M2 seed stock", "uomId", uom))))
                .andExpect(status().isCreated());

        MvcResult orderRes = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + salesOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("customerId", customerId, "warehouseId", wh,
                                "priceListId", priceListId, "orderDate", "2026-12-30",
                                "currencyCode", "UGX", "sourceReference", "M2-PO-1",
                                "lines", List.of(Map.of("productId", product, "orderedQuantity", 4,
                                        "unitOfMeasureId", uom, "unitPrice", 5000, "discountAmount", 0))))))
                .andExpect(status().isCreated()).andReturn();
        long orderId = tree(orderRes).get("id").asLong();
        BigDecimal total = tree(orderRes).get("grandTotal").decimalValue();

        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/submit")
                        .header("Authorization", "Bearer " + salesOfficer))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/approve")
                        .header("Authorization", "Bearer " + salesManager)
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk());

        return new Env(admin, salesOfficer, salesManager, financeOfficer, auditor,
                loc, wh, product, uom, customerId, priceListId, orderId, total);
    }

    @Test
    void localizationAndFinanceBoundaryNfr() throws Exception {
        Env e = setup();
        mvc.perform(get("/api/v1/config/localization")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Africa/Kampala"))
                .andExpect(jsonPath("$.currency").value("UGX"))
                .andExpect(jsonPath("$.dateFormat").value("yyyy-MM-dd"))
                .andExpect(jsonPath("$.storageTimezone").value("UTC"));

        mvc.perform(get("/api/v1/finance/boundary")
                        .header("Authorization", "Bearer " + e.financeOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statutory").value(false))
                .andExpect(jsonPath("$.reconciliationEnabled").value(false))
                .andExpect(jsonPath("$.label").value(
                        "Operational totals are non-statutory and are not reconciled to an accounting system"));
    }

    @Test
    void financeReferencesStayWithinBoundaryAndReconciliationRequiresApproval() throws Exception {
        Env e = setup();
        String invoiceNumber = "INV-" + System.nanoTime();

        mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + e.auditor())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceNumber", invoiceNumber, "salesOrderId", e.approvedOrderId(),
                                "invoiceDate", "2026-12-30", "amount", e.orderTotal(),
                                "currencyCode", "UGX", "sourceSystem", "M2-TEST"))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + e.financeOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceNumber", invoiceNumber, "salesOrderId", e.approvedOrderId(),
                                "invoiceDate", "2026-12-30", "amount", e.orderTotal(),
                                "currencyCode", "USD", "sourceSystem", "M2-TEST"))))
                .andExpect(status().isBadRequest());

        MvcResult invRes = mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + e.financeOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceNumber", invoiceNumber, "salesOrderId", e.approvedOrderId(),
                                "invoiceDate", "2026-12-30", "amount", e.orderTotal(),
                                "currencyCode", "UGX", "sourceSystem", "M2-TEST",
                                "externalReference", "EXT-" + invoiceNumber))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reconciliationStatus").value("UNRECONCILED"))
                .andReturn();
        long invoiceId = tree(invRes).get("id").asLong();

        mvc.perform(post("/api/v1/invoices")
                        .header("Authorization", "Bearer " + e.financeOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceNumber", invoiceNumber, "salesOrderId", e.approvedOrderId(),
                                "invoiceDate", "2026-12-30", "amount", e.orderTotal(),
                                "currencyCode", "UGX", "sourceSystem", "M2-TEST"))))
                .andExpect(status().isConflict());

        String ext = "PAY-" + System.nanoTime();
        MvcResult payRes = mvc.perform(post("/api/v1/payment-references")
                        .header("Authorization", "Bearer " + e.financeOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceId", invoiceId, "externalReference", ext,
                                "amount", e.orderTotal(), "currencyCode", "UGX",
                                "paymentDate", "2026-12-31", "source", "M2-BANK"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reconciliationStatus").value("UNRECONCILED"))
                .andReturn();
        long paymentId = tree(payRes).get("id").asLong();

        mvc.perform(post("/api/v1/payment-references")
                        .header("Authorization", "Bearer " + e.financeOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("invoiceId", invoiceId, "externalReference", ext,
                                "amount", e.orderTotal(), "currencyCode", "UGX",
                                "paymentDate", "2026-12-31", "source", "M2-BANK"))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/payment-references/" + paymentId + "/reconcile")
                        .header("Authorization", "Bearer " + e.financeOfficer()))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/invoices")
                        .param("salesOrderId", String.valueOf(e.approvedOrderId()))
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].invoiceNumber").value(invoiceNumber));

        mvc.perform(get("/api/v1/payment-references")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + e.financeOfficer()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"finance-payment-references.csv\""));
    }

    @Test
    void reportFiltersExportsAndExportAudit() throws Exception {
        Env e = setup();
        mvc.perform(get("/api/v1/reports/sales/orders")
                        .param("from", "2026-12-01").param("to", "2026-12-31")
                        .param("status", "APPROVED")
                        .param("customerId", String.valueOf(e.customerId()))
                        .param("warehouseId", String.valueOf(e.wh()))
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS"))
                .andExpect(jsonPath("$[0].status").value("APPROVED"));

        mvc.perform(get("/api/v1/reports/sales/orders")
                        .param("status", "DRAFT")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/api/v1/reports/sales/by-product")
                        .param("productId", String.valueOf(e.product()))
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productSku").exists());

        mvc.perform(get("/api/v1/reports/sales-summary")
                        .param("groupBy", "product")
                        .param("productId", String.valueOf(e.product()))
                        .param("warehouseId", String.valueOf(e.wh()))
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonStatutory").value(true))
                .andExpect(jsonPath("$.rows[0].groupBy").value("product"));

        mvc.perform(get("/api/v1/reports/sales/orders")
                        .param("format", "xlsx")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));

        mvc.perform(get("/api/v1/reports/procurement/open-orders")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + e.admin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"procurement-open-orders.csv\""));

        mvc.perform(get("/api/v1/reports/distribution/dispatches")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"distribution-dispatches.csv\""));

        MvcResult audits = mvc.perform(get("/api/v1/audit-events")
                        .param("action", "REPORT_EXPORT")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(tree(audits).get("items").size() >= 3);
    }
}
