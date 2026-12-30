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

class SalesIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String salesOfficer, String salesManager, String auditor,
                       Long customerId, Long productId, Long warehouseId, Long priceListId, Long baseUomId) {}

    private Env setup() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String admin = createAdminAndLogin("sadmin-" + suffix);
        Long loc = createLocation(admin, "LS-" + suffix.substring(0, 4).toUpperCase());
        Long wh = createWarehouse(admin, loc, "SW-" + suffix.substring(0, 4).toUpperCase(), "Sales WH");
        Long cat = createCategory(admin, "SC-" + suffix.substring(0, 4).toUpperCase());
        Long uom = createUnit(admin, "S" + suffix.substring(0, 3).toUpperCase());
        Long product = createProduct(admin, "S-SKU-" + suffix.substring(0, 4).toUpperCase(), cat, uom);

        createUser("soff-" + suffix, "SalesPass123!", "SALES_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("smgr-" + suffix, "MgrPass12345!", "SALES_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("saud-" + suffix, "AuditPass123!", "AUDITOR",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        Long officerId = users.findByUsernameIgnoreCase("soff-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                officerId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        String salesOfficer = login("soff-" + suffix, "SalesPass123!");
        String salesManager = login("smgr-" + suffix, "MgrPass12345!");
        String auditor = login("saud-" + suffix, "AuditPass123!");

        MvcResult customerRes = mvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + salesOfficer)
                        .contentType("application/json")
                        .content(json(Map.of(
                                "customerCode", "CUST-" + suffix.substring(0, 5).toUpperCase(),
                                "name", "Acme Buyer " + suffix,
                                "customerType", "BUSINESS",
                                "contactPerson", "John Buyer",
                                "phone", "+256700111222",
                                "email", "buyer@example.test",
                                "address", "Lira, Uganda",
                                "taxIdentifier", "TIN-C-" + suffix.substring(0, 4).toUpperCase()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        Long customerId = tree(customerRes).get("id").asLong();

        MvcResult plRes = mvc.perform(post("/api/v1/price-lists")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of(
                                "code", "PL-" + suffix.substring(0, 5).toUpperCase(),
                                "name", "Standard " + suffix,
                                "currencyCode", "UGX",
                                "validFrom", "2026-01-01",
                                "validTo", "2027-12-31"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long priceListId = tree(plRes).get("id").asLong();
        mvc.perform(post("/api/v1/price-lists/" + priceListId + "/items")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "unitPrice", 5000, "validFrom", "2026-01-01"))))
                .andExpect(status().isCreated());

        // seed stock so availability check passes
        seedReceipt(admin, wh, product, uom, "100");

        return new Env(admin, salesOfficer, salesManager, auditor, customerId, product, wh, priceListId, uom);
    }

    private void seedReceipt(String adminToken, Long wh, Long productId, Long uomId, String qty) throws Exception {
        // admin can't post inventory; create a temp inventory officer
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 6);
        createUser("seedinv-" + suffix, "SeedPass123!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        Long uid = users.findByUsernameIgnoreCase("seedinv-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                .header("Authorization", "Bearer " + adminToken)
                .contentType("application/json")
                .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                        uid, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE)))).andExpect(status().isCreated());
        String token = login("seedinv-" + suffix, "SeedPass123!");
        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(Map.of("productId", productId, "warehouseId", wh,
                                "quantity", new BigDecimal(qty), "sourceReference", "SEED-" + suffix,
                                "reason", "Seed stock", "uomId", uomId))))
                .andExpect(status().isCreated());
    }

    @Test
    void endToEndSalesOrderWorkflowWithPricingStockAndReports() throws Exception {
        Env env = setup();

        // quote
        mvc.perform(get("/api/v1/prices/quote")
                        .param("priceListId", String.valueOf(env.priceListId()))
                        .param("productId", String.valueOf(env.productId()))
                        .param("asOf", "2026-12-30")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unitPrice").value(5000.0));

        // create draft
        MvcResult createRes = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + env.salesOfficer())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "customerId", env.customerId(),
                                "warehouseId", env.warehouseId(),
                                "priceListId", env.priceListId(),
                                "orderDate", "2026-12-30",
                                "currencyCode", "UGX",
                                "sourceReference", "CUST-PO-1",
                                "lines", List.of(Map.of(
                                        "productId", env.productId(),
                                        "orderedQuantity", 10,
                                        "unitOfMeasureId", env.baseUomId(),
                                        "unitPrice", 5000,
                                        "discountAmount", 0))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.grandTotal").value(50000.0))
                .andReturn();
        long orderId = tree(createRes).get("id").asLong();

        // submit
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/submit")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // sales officer cannot approve own order
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/approve")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isForbidden());

        // manager approves
        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/approve")
                        .header("Authorization", "Bearer " + env.salesManager())
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedByUsername").exists());

        // reports visible to auditor
        mvc.perform(get("/api/v1/reports/sales/orders")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderNumber").exists());

        mvc.perform(get("/api/v1/reports/sales/by-customer")
                        .param("customerId", String.valueOf(env.customerId()))
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderCount").value(1));

        // audit history
        mvc.perform(get("/api/v1/audit-events")
                        .param("entityType", "SALES_ORDER")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").exists());
    }

    private String orderIdDoesNotMatter() { return ""; } // not used for assertion

    @Test
    void rejectsInvalidTransitionsAndInsufficientStock() throws Exception {
        Env env = setup();

        // insufficient stock
        MvcResult createRes = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + env.salesOfficer())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "customerId", env.customerId(),
                                "warehouseId", env.warehouseId(),
                                "priceListId", env.priceListId(),
                                "orderDate", "2026-12-30",
                                "lines", List.of(Map.of(
                                        "productId", env.productId(),
                                        "orderedQuantity", 9999,
                                        "unitOfMeasureId", env.baseUomId(),
                                        "unitPrice", 5000))))))
                .andExpect(status().isCreated()).andReturn();
        long orderId = tree(createRes).get("id").asLong();

        mvc.perform(post("/api/v1/sales-orders/" + orderId + "/submit")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isConflict());

        // make valid small order then test reject reason + invalid transition
        MvcResult okRes = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + env.salesOfficer())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "customerId", env.customerId(),
                                "warehouseId", env.warehouseId(),
                                "priceListId", env.priceListId(),
                                "orderDate", "2026-12-30",
                                "lines", List.of(Map.of(
                                        "productId", env.productId(),
                                        "orderedQuantity", 1,
                                        "unitOfMeasureId", env.baseUomId(),
                                        "unitPrice", 5000))))))
                .andExpect(status().isCreated()).andReturn();
        long okId = tree(okRes).get("id").asLong();

        mvc.perform(post("/api/v1/sales-orders/" + okId + "/submit")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk());

        // reject requires reason
        mvc.perform(post("/api/v1/sales-orders/" + okId + "/reject")
                        .header("Authorization", "Bearer " + env.salesManager())
                        .contentType("application/json").content(json(Map.of())))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/sales-orders/" + okId + "/reject")
                        .header("Authorization", "Bearer " + env.salesManager())
                        .contentType("application/json").content(json(Map.of("reason", "Bad terms"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // cannot approve rejected
        mvc.perform(post("/api/v1/sales-orders/" + okId + "/approve")
                        .header("Authorization", "Bearer " + env.salesManager()))
                .andExpect(status().isConflict());
    }
}
