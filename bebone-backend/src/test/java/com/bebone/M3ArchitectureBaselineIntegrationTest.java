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

class M3ArchitectureBaselineIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String manager, String officer, String scopedOfficer,
                       Long loc, Long otherLoc, Long wh1, Long wh2, Long whOther,
                       Long product, Long uom) {}

    private Env setup() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String admin = createAdminAndLogin("m3adm" + s);
        Long loc = createLocation(admin, "L31" + s);
        Long otherLoc = createLocation(admin, "L32" + s);
        Long wh1 = createWarehouse(admin, loc, "W31" + s, "M3 Source WH");
        Long wh2 = createWarehouse(admin, loc, "W32" + s, "M3 Destination WH");
        Long whOther = createWarehouse(admin, otherLoc, "W33" + s, "M3 Outside WH");
        Long cat = createCategory(admin, "C31" + s);
        Long uom = createUnit(admin, "U31" + s);
        Long product = createProduct(admin, "SKU31" + s, cat, uom);

        createUser("m3mgr" + s, "MgrPass12345!", "GENERAL_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m3off" + s, "OffPass12345!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m3scoped" + s, "OffPass12345!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        String manager = login("m3mgr" + s, "MgrPass12345!");
        String officer = login("m3off" + s, "OffPass12345!");
        String scopedOfficer = login("m3scoped" + s, "OffPass12345!");
        return new Env(admin, manager, officer, scopedOfficer, loc, otherLoc, wh1, wh2, whOther, product, uom);
    }

    @Test
    void architectureBaselineEndpointsAndLocationScope() throws Exception {
        Env e = setup();

        mvc.perform(post("/api/v1/stock-receipts")
                        .header("Authorization", "Bearer " + e.officer())
                        .header("Idempotency-Key", "m3-rcpt-" + e.wh1())
                        .contentType("application/json")
                        .content(json(Map.of("productId", e.product(), "warehouseId", e.wh1(),
                                "quantity", new BigDecimal("20"), "sourceReference", "M3-SEED",
                                "reason", "Baseline seed", "uomId", e.uom()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityDelta").value(20));

        mvc.perform(get("/api/v1/warehouses/" + e.wh1() + "/stock")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantityOnHand").value(20));

        mvc.perform(get("/api/v1/stock-movements")
                        .param("warehouseId", String.valueOf(e.wh1()))
                        .param("status", "POSTED")
                        .param("page", "0").param("size", "10")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reference").exists());

        mvc.perform(get("/api/v1/warehouses/" + e.whOther() + "/stock")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isForbidden());

        MvcResult transferRes = mvc.perform(post("/api/v1/stock-transfers")
                        .header("Authorization", "Bearer " + e.officer())
                        .header("Idempotency-Key", "m3-trf-" + e.wh1())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "sourceWarehouseId", e.wh1(), "destinationWarehouseId", e.wh2(),
                                "sourceReference", "M3-TRF", "reason", "Baseline transfer",
                                "lines", List.of(Map.of("productId", e.product(), "quantity", 5,
                                        "uomId", e.uom()))))))
                .andExpect(status().isCreated())
                .andReturn();
        long transferId = tree(transferRes).get("id").asLong();

        mvc.perform(post("/api/v1/stock-transfers/" + transferId + "/submit")
                        .header("Authorization", "Bearer " + e.officer()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/stock-transfers/" + transferId + "/dispatch")
                        .header("Authorization", "Bearer " + e.manager())
                        .contentType("application/json")
                        .content(json(Map.of("comments", "Dispatch both legs"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));

        mvc.perform(get("/api/v1/warehouses/" + e.wh2() + "/stock")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantityOnHand").value(5));

        mvc.perform(post("/api/v1/stock-transfers/" + transferId + "/receive")
                        .header("Authorization", "Bearer " + e.officer())
                        .contentType("application/json")
                        .content(json(Map.of("comments", "Destination receipt confirmed"))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/audit-events")
                        .param("action", "STOCK_TRANSFER_RECEIVED")
                        .header("Authorization", "Bearer " + e.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("STOCK_TRANSFER_RECEIVED"));

        mvc.perform(get("/api/v1/reports/inventory-summary")
                        .param("warehouseId", String.valueOf(e.wh1()))
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonStatutory").value(true))
                .andExpect(jsonPath("$.rows[0].quantityOnHand").value(15));

        mvc.perform(get("/api/v1/reports/sales-summary")
                        .param("groupBy", "customer")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financeBoundaryLabel").exists());

        mvc.perform(get("/api/v1/reports/inventory-summary")
                        .param("warehouseId", String.valueOf(e.whOther()))
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void baselineReportExportsAreAuditedAndLocationScoped() throws Exception {
        Env e = setup();
        mvc.perform(post("/api/v1/stock-receipts")
                        .header("Authorization", "Bearer " + e.officer())
                        .header("Idempotency-Key", "m3-exp-" + e.wh1())
                        .contentType("application/json")
                        .content(json(Map.of("productId", e.product(), "warehouseId", e.wh1(),
                                "quantity", new BigDecimal("7"), "sourceReference", "M3-EXP",
                                "reason", "Export seed", "uomId", e.uom()))))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/reports/inventory-summary")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"inventory-summary.csv\""))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("quantityOnHand")));

        mvc.perform(get("/api/v1/reports/inventory-summary")
                        .param("format", "xlsx")
                        .header("Authorization", "Bearer " + e.scopedOfficer()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));

        mvc.perform(get("/api/v1/reports/sales-summary")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + e.admin()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"sales-summary.csv\""));

        MvcResult audits = mvc.perform(get("/api/v1/audit-events")
                        .param("action", "REPORT_EXPORT")
                        .header("Authorization", "Bearer " + e.admin()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(tree(audits).get("items").size() >= 3);
    }
}
