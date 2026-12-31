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

class M1DiscoveryScopeIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String manager, String invOfficer, String salesOfficer,
                       String salesManager, String auditor, String financeOfficer,
                       Long loc, Long otherLoc, Long wh, Long otherWh,
                       Long product, Long uom, Long customerId, Long priceListId) {}

    private Env setup() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String admin = createAdminAndLogin("m1adm" + s);
        Long loc = createLocation(admin, "L11" + s);
        Long otherLoc = createLocation(admin, "L12" + s);
        Long wh = createWarehouse(admin, loc, "W11" + s, "M1 WH");
        Long otherWh = createWarehouse(admin, otherLoc, "W12" + s, "M1 Other WH");
        Long cat = createCategory(admin, "C11" + s);
        Long uom = createUnit(admin, "U11" + s);
        Long product = createProduct(admin, "SKU11" + s, cat, uom);

        createUser("m1mgr" + s, "MgrPass12345!", "GENERAL_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m1inv" + s, "InvPass12345!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m1soff" + s, "SalesPass123!", "SALES_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("m1smgr" + s, "MgrPass12345!", "SALES_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m1aud" + s, "AuditPass123!", "AUDITOR",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m1fin" + s, "FinPass12345!", "FINANCE_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);

        String manager = login("m1mgr" + s, "MgrPass12345!");
        String invOfficer = login("m1inv" + s, "InvPass12345!");
        String salesOfficer = login("m1soff" + s, "SalesPass123!");
        String salesManager = login("m1smgr" + s, "MgrPass12345!");
        String auditor = login("m1aud" + s, "AuditPass123!");
        String financeOfficer = login("m1fin" + s, "FinPass12345!");

        Long invId = users.findByUsernameIgnoreCase("m1inv" + s).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                invId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        MvcResult custRes = mvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + salesOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("customerCode", "M1C" + s, "name", "M1 Buyer",
                                "customerType", "BUSINESS", "contactPerson", "John",
                                "phone", "+256700111222", "email", "m1@example.test",
                                "address", "Lira, Uganda", "taxIdentifier", "TIN-M1-" + s))))
                .andExpect(status().isCreated()).andReturn();
        Long customerId = tree(custRes).get("id").asLong();

        MvcResult plRes = mvc.perform(post("/api/v1/price-lists")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "M1PL" + s, "name", "M1 Price List",
                                "currencyCode", "UGX", "validFrom", "2026-01-01", "validTo", "2027-12-31"))))
                .andExpect(status().isCreated()).andReturn();
        Long priceListId = tree(plRes).get("id").asLong();
        mvc.perform(post("/api/v1/price-lists/" + priceListId + "/items")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "unitPrice", 5000, "validFrom", "2026-01-01"))))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + invOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "warehouseId", wh,
                                "quantity", new BigDecimal("100"), "sourceReference", "M1-SEED",
                                "reason", "M1 seed stock", "uomId", uom))))
                .andExpect(status().isCreated());

        MvcResult countRes = mvc.perform(post("/api/v1/inventory/counts")
                        .header("Authorization", "Bearer " + invOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("warehouseId", wh, "sourceReference", "M1-COUNT",
                                "notes", "M1 accuracy check",
                                "lines", List.of(Map.of("productId", product, "countedQuantity", 95,
                                        "varianceReason", "Physical count shortfall"))))))
                .andExpect(status().isCreated()).andReturn();
        long countId = tree(countRes).get("id").asLong();
        mvc.perform(post("/api/v1/inventory/counts/" + countId + "/submit")
                        .header("Authorization", "Bearer " + invOfficer))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/inventory/counts/" + countId + "/post")
                        .header("Authorization", "Bearer " + manager)
                        .contentType("application/json").content(json(Map.of("comments", "Posted"))))
                .andExpect(status().isOk());

        MvcResult orderRes = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + salesOfficer)
                        .contentType("application/json")
                        .content(json(Map.of("customerId", customerId, "warehouseId", wh,
                                "priceListId", priceListId, "orderDate", "2026-12-30",
                                "currencyCode", "UGX", "sourceReference", "M1-PO-1",
                                "lines", List.of(Map.of("productId", product, "orderedQuantity", 2,
                                        "unitOfMeasureId", uom, "unitPrice", 5000, "discountAmount", 0))))))
                .andExpect(status().isCreated()).andReturn();
        long orderId = tree(orderRes).get("id").asLong();
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/submit")
                        .header("Authorization", "Bearer " + salesOfficer))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/approve")
                        .header("Authorization", "Bearer " + salesManager)
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk());

        return new Env(admin, manager, invOfficer, salesOfficer, salesManager, auditor,
                financeOfficer, loc, otherLoc, wh, otherWh, product, uom, customerId, priceListId);
    }

    @Test
    void dashboardKpisAndNonStatutoryBoundary() throws Exception {
        Env e = setup();
        MvcResult res = mvc.perform(get("/api/v1/reports/dashboard")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS"))
                .andExpect(jsonPath("$.nonStatutory").value(true))
                .andExpect(jsonPath("$.currency").value("UGX"))
                .andExpect(jsonPath("$.timezone").value("Africa/Kampala"))
                .andExpect(jsonPath("$.sections.inventory").exists())
                .andExpect(jsonPath("$.sections.sales").exists())
                .andExpect(jsonPath("$.sections.finance").exists())
                .andExpect(jsonPath("$.sections.audit").exists())
                .andReturn();
        var body = tree(res);
        assertEquals(5.00, body.get("kpis").get("stockVariancePercent").asDouble(), 0.01);
        assertEquals(100.00, body.get("kpis").get("movementTraceabilityPercent").asDouble(), 0.01);
        assertEquals(100.00, body.get("kpis").get("statusVisibilityPercent").asDouble(), 0.01);
        assertEquals(100.00, body.get("kpis").get("criticalActionAuditCoveragePercent").asDouble(), 0.01);
        assertEquals(2, body.get("warehouseScope").size());
        assertTrue(body.get("financeBoundaryLabel").asText().contains("non-statutory"));

        mvc.perform(get("/api/v1/reports/dashboard")
                        .param("from", "2027-01-01").param("to", "2027-01-02")
                        .header("Authorization", "Bearer " + e.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.stockVariancePercent").doesNotExist());
    }

    @Test
    void dashboardIsRoleAppropriateAndWarehouseScoped() throws Exception {
        Env e = setup();

        MvcResult salesRes = mvc.perform(get("/api/v1/reports/dashboard")
                        .header("Authorization", "Bearer " + e.salesOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.sales").exists())
                .andExpect(jsonPath("$.sections.distribution").exists())
                .andExpect(jsonPath("$.sections.finance").doesNotExist())
                .andExpect(jsonPath("$.sections.audit").doesNotExist())
                .andReturn();
        assertEquals(1, tree(salesRes).get("warehouseScope").size());
        assertEquals(e.wh(), tree(salesRes).get("warehouseScope").get(0).asLong());

        mvc.perform(get("/api/v1/reports/dashboard")
                        .param("warehouseId", String.valueOf(e.otherWh()))
                        .header("Authorization", "Bearer " + e.salesOfficer()))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/reports/dashboard")
                        .header("Authorization", "Bearer " + e.financeOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.finance").exists())
                .andExpect(jsonPath("$.sections.audit").doesNotExist());
    }
}
