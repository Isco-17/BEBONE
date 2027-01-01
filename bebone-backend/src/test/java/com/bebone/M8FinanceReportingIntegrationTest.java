package com.bebone;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class M8FinanceReportingIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String finance, String auditor, String outsider,
                       Long wh1, Long wh2, Long productId, Long customerId, Long supplierId, Long poId, Long salesOrderId) {}

    private Env setup() throws Exception {
        String sfx = java.util.UUID.randomUUID().toString().substring(0, 8);
        String admin = createAdminAndLogin("m8admin-" + sfx);
        Long loc1 = createLocation(admin, "M8L1-" + sfx.substring(0,4).toUpperCase());
        Long loc2 = createLocation(admin, "M8L2-" + sfx.substring(0,4).toUpperCase());
        Long wh1 = createWarehouse(admin, loc1, "M8W1-" + sfx.substring(0,3).toUpperCase(), "M8 WH1");
        Long wh2 = createWarehouse(admin, loc2, "M8W2-" + sfx.substring(0,3).toUpperCase(), "M8 WH2");
        Long cat = createCategory(admin, "M8C-" + sfx.substring(0,4).toUpperCase());
        Long uom = createUnit(admin, "M8" + sfx.substring(0,2).toUpperCase());
        Long product = createProduct(admin, "M8SKU-" + sfx.substring(0,4).toUpperCase(), cat, uom);

        createUser("m8fin-" + sfx, "FinancePass123!", "FINANCE_OFFICER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m8aud-" + sfx, "AuditPass123!", "AUDITOR", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m8out-" + sfx, "StorePass123!", "INVENTORY_OFFICER", com.bebone.users.UserRole.ScopeType.LOCATION, loc2);
        Long outId = users.findByUsernameIgnoreCase("m8out-" + sfx).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh2 + "/users").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                        outId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE)))).andExpect(status().isCreated());
        String finance = login("m8fin-" + sfx, "FinancePass123!");
        String auditor = login("m8aud-" + sfx, "AuditPass123!");
        String outsider = login("m8out-" + sfx, "StorePass123!");

        // seed stock in wh1
        createUser("m8inv-" + sfx, "InventoryPass123!", "INVENTORY_OFFICER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        Long invId = users.findByUsernameIgnoreCase("m8inv-" + sfx).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh1 + "/users").header("Authorization", "Bearer " + admin)
                .contentType("application/json").content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                        invId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE)))).andExpect(status().isCreated());
        String inv = login("m8inv-" + sfx, "InventoryPass123!");
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + inv)
                .contentType("application/json").content(json(Map.of("productId", product, "warehouseId", wh1,
                        "quantity", new BigDecimal("10"), "sourceReference", "SEED-M8-" + sfx, "reason", "seed", "uomId", uom))))
                .andExpect(status().isCreated());

        // supplier + PO + GRN (cost source)
        createUser("m8proc-" + sfx, "ProcurementPass123!", "PROCUREMENT_OFFICER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m8mgr-" + sfx, "MgrPass12345!", "GENERAL_MANAGER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        String proc = login("m8proc-" + sfx, "ProcurementPass123!");
        String mgr = login("m8mgr-" + sfx, "MgrPass12345!");
        MvcResult supplierRes = mvc.perform(post("/api/v1/suppliers").header("Authorization", "Bearer " + proc)
                .contentType("application/json").content(json(Map.of("supplierCode","SUPM8-"+sfx.substring(0,4).toUpperCase(),
                        "businessName","M8 Supplier","contactPerson","C","phone","+256700000001","email","s@example.test","address","Lira"))))
                .andExpect(status().isCreated()).andReturn();
        Long supplierId = tree(supplierRes).get("id").asLong();
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders").header("Authorization", "Bearer " + proc)
                .contentType("application/json").content(json(Map.of("supplierId", supplierId, "orderDate","2026-12-20","expectedDeliveryDate","2027-01-05",
                        "currencyCode","UGX","lines", List.of(Map.of("productId",product,"orderedQuantity",10,"unitPrice",2000,"baseUomId",uom))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(poRes).get("id").asLong();
        long poLineId = tree(poRes).get("lines").get(0).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/"+poId+"/submit").header("Authorization","Bearer "+proc)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/"+poId+"/approve").header("Authorization","Bearer "+mgr)
                .contentType("application/json").content(json(Map.of("comment","ok")))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/"+poId+"/issue").header("Authorization","Bearer "+proc)).andExpect(status().isOk());
        MvcResult grnRes = mvc.perform(post("/api/v1/goods-receipts").header("Authorization","Bearer "+inv)
                .contentType("application/json").content(json(Map.of("purchaseOrderId",poId,"warehouseId",wh1,"supplierDeliveryReference","DEL-M8",
                        "lines", List.of(Map.of("purchaseOrderLineId",poLineId,"deliveredQuantity",10,"acceptedQuantity",8,"rejectedQuantity",2,"rejectionReason","Damaged"))))))
                .andExpect(status().isCreated()).andReturn();
        long grnId = tree(grnRes).get("id").asLong();
        mvc.perform(post("/api/v1/goods-receipts/"+grnId+"/post").header("Authorization","Bearer "+inv)).andExpect(status().isOk());

        // customer + approved sales order
        createUser("m8so-" + sfx, "SalesPass123!", "SALES_OFFICER", com.bebone.users.UserRole.ScopeType.LOCATION, loc1);
        Long soIdUser = users.findByUsernameIgnoreCase("m8so-" + sfx).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh1 + "/users").header("Authorization","Bearer "+admin)
                .contentType("application/json").content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                        soIdUser, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE)))).andExpect(status().isCreated());
        createUser("m8sm-" + sfx, "MgrPass12345!", "SALES_MANAGER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        String salesOfficer = login("m8so-" + sfx, "SalesPass123!");
        String salesMgr = login("m8sm-" + sfx, "MgrPass12345!");
        MvcResult custRes = mvc.perform(post("/api/v1/customers").header("Authorization","Bearer "+salesOfficer)
                .contentType("application/json").content(json(Map.of("customerCode","CUSTM8-"+sfx.substring(0,4).toUpperCase(),"name","M8 Customer","customerType","BUSINESS","contactPerson","P","phone","+256700000002","email","c@example.test","address","Lira"))))
                .andExpect(status().isCreated()).andReturn();
        Long customerId = tree(custRes).get("id").asLong();
        MvcResult soRes = mvc.perform(post("/api/v1/sales-orders").header("Authorization","Bearer "+salesOfficer)
                .contentType("application/json").content(json(Map.of("customerId",customerId,"warehouseId",wh1,"orderDate","2026-12-28","currencyCode","UGX",
                        "lines", List.of(Map.of("productId",product,"orderedQuantity",2,"unitOfMeasureId",uom,"unitPrice",5000,"discountAmount",0))))))
                .andExpect(status().isCreated()).andReturn();
        long soId = tree(soRes).get("id").asLong();
        mvc.perform(post("/api/v1/sales-orders/"+soId+"/submit").header("Authorization","Bearer "+salesOfficer)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/sales-orders/"+soId+"/approve").header("Authorization","Bearer "+salesMgr)
                .contentType("application/json").content(json(Map.of("comment","ok")))).andExpect(status().isOk());

        return new Env(admin, finance, auditor, outsider, wh1, wh2, product, customerId, supplierId, poId, soId);
    }

    @Test
    void financeDashboardAndReportsAreScopedNonStatutoryAndTraceable() throws Exception {
        Env env = setup();

        MvcResult dash = mvc.perform(get("/api/v1/reports/dashboard/finance")
                        .param("warehouseId", String.valueOf(env.wh1()))
                        .header("Authorization", "Bearer " + env.finance()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-BEBONE-Finance-Boundary", "NON_STATUTORY_OPERATIONAL_TOTALS"))
                .andReturn();
        JsonNode body = tree(dash);
        assertTrue(body.get("meta").get("nonStatutory").asBoolean());
        assertTrue(body.get("meta").get("financeBoundaryLabel").asText().contains("non-statutory"));
        assertTrue(body.get("kpis").toString().contains("grossSalesValue"));
        assertTrue(body.get("sections").get("financeBoundary").get("statutory").asBoolean() == false);

        MvcResult sales = mvc.perform(get("/api/v1/reports/sales/products")
                        .param("warehouseId", String.valueOf(env.wh1()))
                        .param("from", "2026-12-01").param("to", "2026-12-31")
                        .header("Authorization", "Bearer " + env.finance()))
                .andExpect(status().isOk()).andReturn();
        JsonNode salesBody = tree(sales);
        assertTrue(salesBody.get("rows").size() >= 1);
        assertEquals(0, new BigDecimal("10000.0000").compareTo(salesBody.get("totals").get("grossValue").decimalValue()));
        assertEquals(0, new BigDecimal("10000.0000").compareTo(salesBody.get("totals").get("netValue").decimalValue()));

        MvcResult valuation = mvc.perform(get("/api/v1/reports/inventory/valuation")
                        .param("warehouseId", String.valueOf(env.wh1()))
                        .header("Authorization", "Bearer " + env.finance()))
                .andExpect(status().isOk()).andReturn();
        JsonNode val = tree(valuation);
        assertEquals("WEIGHTED_AVERAGE_RECEIPT_COST", val.get("totals").get("costingMethod").asText());
        assertTrue(val.get("rows").size() >= 1);
        assertEquals("VALUED", val.get("rows").get(0).get("valuationStatus").asText());
        // 18 units on hand (10 seed + 8 accepted receipt) * 2000 = 36000
        assertEquals(0, new BigDecimal("36000.0000").compareTo(val.get("totals").get("totalValuedAmount").decimalValue()));

        // scoped user cannot access other warehouse report/export
        mvc.perform(get("/api/v1/reports/inventory/valuation")
                        .param("warehouseId", String.valueOf(env.wh1()))
                        .header("Authorization", "Bearer " + env.outsider()))
                .andExpect(status().isForbidden());

        // export matches and is audited
        MvcResult export = mvc.perform(get("/api/v1/reports/sales/products")
                        .param("warehouseId", String.valueOf(env.wh1()))
                        .param("from", "2026-12-01").param("to", "2026-12-31")
                        .param("format", "csv")
                        .header("Authorization", "Bearer " + env.finance()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("sales-by-product.csv")))
                .andReturn();
        String csv = export.getResponse().getContentAsString();
        assertTrue(csv.contains("grossValue"));
        assertTrue(csv.contains("netValue"));

        MvcResult audit = mvc.perform(get("/api/v1/audit-events").param("action","REPORT_EXPORT")
                        .header("Authorization","Bearer "+env.admin()))
                .andExpect(status().isOk()).andReturn();
        assertTrue(tree(audit).get("items").size() >= 1);

        // readiness/boundary
        mvc.perform(get("/api/v1/finance/readiness").header("Authorization","Bearer "+env.finance()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonStatutory").value(true))
                .andExpect(jsonPath("$.knownLimitations").isArray());
    }
}
