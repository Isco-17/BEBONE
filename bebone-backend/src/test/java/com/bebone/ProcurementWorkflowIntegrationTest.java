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

class ProcurementWorkflowIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String procurement, String manager, String generalManager,
                       String store, String storeSecond, String auditor,
                       String suffix, Long locationA, Long locationB, Long warehouseA, Long warehouseB,
                       Long categoryId, Long baseUomId, Long productId, Long supplierId) {}

    private Env setup() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String prefix = suffix.substring(0, 4).toUpperCase();
        String admin = createAdminAndLogin("m5admin-" + suffix);
        Long locA = createLocation(admin, "LA-" + prefix);
        Long locB = createLocation(admin, "LB-" + prefix);
        Long whA = createWarehouse(admin, locA, "WHA-" + prefix, "Main WH " + prefix);
        Long whB = createWarehouse(admin, locB, "WHB-" + prefix, "Secondary WH " + prefix);
        Long cat = createCategory(admin, "CAT-" + prefix);
        Long uom = createUnit(admin, "U-" + prefix);
        Long product = createProduct(admin, "SKU-" + prefix, cat, uom);

        createUser("m5proc-" + suffix, "ProcPass123!", "PROCUREMENT_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m5mgr-" + suffix, "MgrPass1234!", "PROCUREMENT_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m5gm-" + suffix, "GmPass12345!", "GENERAL_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("m5store-" + suffix, "StorePass1234!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, locA);
        createUser("m5store2-" + suffix, "StorePass1234!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, locB);
        createUser("m5aud-" + suffix, "AudPass12345!", "AUDITOR",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);

        grantWarehouse(admin, whA, "m5store-" + suffix, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE);
        grantWarehouse(admin, whB, "m5store2-" + suffix, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE);

        String procurement = login("m5proc-" + suffix, "ProcPass123!");
        String manager = login("m5mgr-" + suffix, "MgrPass1234!");
        String generalManager = login("m5gm-" + suffix, "GmPass12345!");
        String store = login("m5store-" + suffix, "StorePass1234!");
        String storeSecond = login("m5store2-" + suffix, "StorePass1234!");
        String auditor = login("m5aud-" + suffix, "AudPass12345!");

        MvcResult supplierRes = mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + procurement)
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierCode", "SUP-" + prefix,
                                "businessName", "Verified Supplies " + prefix,
                                "businessIdentifier", "TIN-" + prefix,
                                "contactPerson", "Jane Doe",
                                "phone", "+256700000000",
                                "email", "orders@example.test",
                                "address", "Lira, Uganda"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.businessIdentifier").value("TIN-" + prefix))
                .andReturn();
        Long supplierId = tree(supplierRes).get("id").asLong();

        return new Env(admin, procurement, manager, generalManager, store, storeSecond, auditor, suffix,
                locA, locB, whA, whB, cat, uom, product, supplierId);
    }

    private void grantWarehouse(String admin, Long warehouseId, String username,
                                com.bebone.locations.WarehouseAccess.AccessLevel level) throws Exception {
        Long userId = users.findByUsernameIgnoreCase(username).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + warehouseId + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(userId, level))))
                .andExpect(status().isCreated());
    }

    private JsonNode createIssuedPo(Env env, String token, BigDecimal quantity, BigDecimal unitPrice) throws Exception {
        return createIssuedPo(env, token, null, quantity, unitPrice);
    }

    private JsonNode createIssuedPo(Env env, String token, String supplierInvoiceReference,
                                    BigDecimal quantity, BigDecimal unitPrice) throws Exception {
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierId", env.supplierId(),
                                "orderDate", "2026-12-29",
                                "expectedDeliveryDate", "2027-01-15",
                                "currencyCode", "UGX",
                                "supplierInvoiceReference", supplierInvoiceReference == null ? "" : supplierInvoiceReference,
                                "lines", List.of(Map.of("productId", env.productId(),
                                        "orderedQuantity", quantity.toPlainString(),
                                        "unitPrice", unitPrice.toPlainString(),
                                        "baseUomId", env.baseUomId()))))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode po = tree(poRes);
        long poId = po.get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.generalManager())
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return po;
    }

    private BigDecimal balance(String token, Long warehouseId, Long productId) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/inventory/balances")
                        .param("warehouseId", String.valueOf(warehouseId))
                        .param("productId", String.valueOf(productId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        var items = tree(result).get("items");
        return items.isEmpty() ? BigDecimal.ZERO : items.get(0).get("quantityOnHand").decimalValue();
    }

    @Test
    void supplierBusinessIdentifierAndProductLinksAreEnforced() throws Exception {
        Env env = setup();

        mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierCode", "SUP-DUP-" + env.suffix(),
                                "businessName", "Duplicate TIN",
                                "businessIdentifier", "tin-" + env.suffix().substring(0, 4).toUpperCase()))))
                .andExpect(status().isConflict());

        MvcResult linkRes = mvc.perform(post("/api/v1/suppliers/" + env.supplierId() + "/products")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("productId", env.productId(),
                                "supplierProductCode", "ACME-SKU-1",
                                "leadTimeDays", 7,
                                "preferredFlag", true,
                                "notes", "Primary source"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierProductCode").value("ACME-SKU-1"))
                .andReturn();
        long linkId = tree(linkRes).get("id").asLong();

        mvc.perform(post("/api/v1/suppliers/" + env.supplierId() + "/products")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("productId", env.productId(), "leadTimeDays", 3))))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/v1/suppliers/" + env.supplierId())
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productLinks.length()").value(1))
                .andExpect(jsonPath("$.productLinks[0].preferredFlag").value(true));

        mvc.perform(put("/api/v1/suppliers/" + env.supplierId() + "/products/" + env.productId())
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("productId", env.productId(),
                                "supplierProductCode", "acme-sku-1",
                                "leadTimeDays", 10,
                                "preferredFlag", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leadTimeDays").value(10))
                .andExpect(jsonPath("$.preferredFlag").value(false));

        mvc.perform(delete("/api/v1/suppliers/" + env.supplierId() + "/products/" + env.productId())
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isNoContent());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM supplier_products WHERE id = ?", Integer.class, linkId));

        mvc.perform(post("/api/v1/suppliers/" + env.supplierId() + "/products")
                        .header("Authorization", "Bearer " + env.auditor())
                        .contentType("application/json")
                        .content(json(Map.of("productId", env.productId()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void directPurchaseHighValueCurrencyAndRejectControlsAreEnforced() throws Exception {
        Env env = setup();
        String managerPoPayload = json(Map.of(
                "supplierId", env.supplierId(),
                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-15",
                "currencyCode", "UGX",
                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 1,
                        "unitPrice", 1000, "baseUomId", env.baseUomId()))));

        mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.manager())
                        .contentType("application/json").content(managerPoPayload))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierId", env.supplierId(),
                                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-15",
                                "currencyCode", "USD",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 1,
                                        "unitPrice", 1000, "baseUomId", env.baseUomId()))))))
                .andExpect(status().isBadRequest());

        MvcResult highValue = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierId", env.supplierId(),
                                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-15",
                                "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 1,
                                        "unitPrice", 150000000, "baseUomId", env.baseUomId()))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(highValue).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.manager())
                        .contentType("application/json").content(json(Map.of("comment", "ok"))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/reject")
                        .header("Authorization", "Bearer " + env.manager())
                        .contentType("application/json").content(json(Map.of("comment", "Exceeds delegated authority"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.generalManager())
                        .contentType("application/json").content(json(Map.of("comment", "High value approved"))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/reject")
                        .header("Authorization", "Bearer " + env.generalManager())
                        .contentType("application/json").content(json(Map.of("comment", "too late"))))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCannotSelfApproveRequisitionsOrPurchaseOrders() throws Exception {
        Env env = setup();
        MvcResult reqRes = mvc.perform(post("/api/v1/purchase-requisitions")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(Map.of("requiredBy", "2027-02-01", "justification", "Admin request",
                                "lines", List.of(Map.of("productId", env.productId(), "quantity", 1,
                                        "baseUomId", env.baseUomId()))))))
                .andExpect(status().isCreated()).andReturn();
        long reqId = tree(reqRes).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/submit")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/approve")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json").content(json(Map.of("comment", "self"))))
                .andExpect(status().isForbidden());

        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(Map.of("supplierId", env.supplierId(),
                                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-15",
                                "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 1,
                                        "unitPrice", 1000, "baseUomId", env.baseUomId()))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(poRes).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json").content(json(Map.of("comment", "self"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void poAmendmentRequiresReasonAndReapprovalAndRecordsHistory() throws Exception {
        Env env = setup();
        JsonNode po = createIssuedPo(env, env.procurement(), "INV-BEFORE", new BigDecimal("10"), new BigDecimal("1000"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();

        Map<String, Object> lines = Map.of("productId", env.productId(), "orderedQuantity", 12,
                "unitPrice", 1200, "baseUomId", env.baseUomId());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/amend")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("reason", " ", "expectedDeliveryDate", "2027-01-20",
                                "lines", List.of(lines)))))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/amend")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("reason", "Supplier price revision confirmed by procurement manager",
                                "expectedDeliveryDate", "2027-01-20",
                                "supplierInvoiceReference", "INV-AMENDED",
                                "lines", List.of(lines)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.amendmentCount").value(1))
                .andExpect(jsonPath("$.totalAmount").value(14400.0))
                .andExpect(jsonPath("$.supplierInvoiceReference").value("INV-AMENDED"));

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 1, "acceptedQuantity", 1, "rejectedQuantity", 0))))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.generalManager())
                        .contentType("application/json").content(json(Map.of("comment", "Approved amendment"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk());

        MvcResult eventsRes = mvc.perform(get("/api/v1/procurement/approval-events")
                        .param("documentType", "PURCHASE_ORDER")
                        .param("documentId", String.valueOf(poId))
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andReturn();
        List<String> actions = new java.util.ArrayList<>();
        eventsRes.getResponse().getContentAsString();
        for (JsonNode event : tree(eventsRes)) actions.add(event.get("action").asText());
        assertTrue(actions.contains("AMENDMENT_PENDING_APPROVAL"));
        assertTrue(actions.contains("AMENDED"));
        assertTrue(actions.contains("APPROVED"));

        mvc.perform(get("/api/v1/audit-events")
                        .param("entityType", "PURCHASE_ORDER")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action == 'PURCHASE_ORDER_AMENDED')]").exists());
    }

    @Test
    void amendmentCannotReduceBelowReceivedAndCloseBlocksFurtherReceiving() throws Exception {
        Env env = setup();
        JsonNode po = createIssuedPo(env, env.procurement(), new BigDecimal("10"), new BigDecimal("1000"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();

        MvcResult grnRes = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 6, "acceptedQuantity", 6, "rejectedQuantity", 0))))))
                .andExpect(status().isCreated()).andReturn();
        long grnId = tree(grnRes).get("id").asLong();
        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/amend")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("reason", "Reduce order", "expectedDeliveryDate", "2027-01-20",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 4,
                                        "unitPrice", 1000, "baseUomId", env.baseUomId()))))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/close")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json").content(json(Map.of("reason", ""))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/close")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json").content(json(Map.of("reason", "Remaining balance cancelled by buyer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.lines[0].lineStatus").value("CANCELLED"));

        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 4, "acceptedQuantity", 4, "rejectedQuantity", 0))))))
                .andExpect(status().isConflict());
    }

    @Test
    void overDeliveryOverrideReversalAndPostedGrnImmutabilityAreEnforced() throws Exception {
        Env env = setup();
        JsonNode po = createIssuedPo(env, env.procurement(), new BigDecimal("10"), new BigDecimal("1000"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();

        Map<String, Object> overLine = Map.of("purchaseOrderLineId", poLineId,
                "deliveredQuantity", 12, "acceptedQuantity", 10, "rejectedQuantity", 2,
                "rejectionReason", "Damaged cartons");

        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "overDeliveryOverride", true, "overrideReason", "Authorised replacement",
                                "lines", List.of(overLine)))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "lines", List.of(overLine)))))
                .andExpect(status().isConflict());

        MvcResult grnRes = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "supplierInvoiceReference", "INV-DEL-001",
                                "overDeliveryOverride", true,
                                "overrideReason", "Replacement cartons authorised by administrator",
                                "lines", List.of(overLine)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overDeliveryOverride").value(true))
                .andExpect(jsonPath("$.supplierInvoiceReference").value("INV-DEL-001"))
                .andReturn();
        long grnId = tree(grnRes).get("id").asLong();

        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.admin())
                        .header("Idempotency-Key", "M5-OVER-" + env.suffix()))
                .andExpect(status().isOk());
        assertEquals(0, new BigDecimal("10").compareTo(balance(env.auditor(), env.warehouseA(), env.productId())));

        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.admin())
                        .header("Idempotency-Key", "M5-OVER-" + env.suffix()))
                .andExpect(status().isConflict());
        assertEquals(0, new BigDecimal("10").compareTo(balance(env.auditor(), env.warehouseA(), env.productId())));

        assertThrows(Exception.class, () -> jdbc.update(
                "UPDATE goods_receipt_lines SET accepted_quantity = 9 WHERE goods_receipt_id = ?", grnId));
        assertThrows(Exception.class, () -> jdbc.update(
                "DELETE FROM goods_receipts WHERE id = ?", grnId));

        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/reverse")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json").content(json(Map.of("reason", "Mis-keyed delivery note"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"))
                .andExpect(jsonPath("$.lines[0].reversalMovementId").isNumber());

        assertEquals(0, BigDecimal.ZERO.compareTo(balance(env.auditor(), env.warehouseA(), env.productId())));
        mvc.perform(get("/api/v1/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.lines[0].outstandingQuantity").value(10.0));

        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/reverse")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json").content(json(Map.of("reason", "Again"))))
                .andExpect(status().isConflict());

        MvcResult eventsRes = mvc.perform(get("/api/v1/procurement/approval-events")
                        .param("documentType", "GOODS_RECEIPT")
                        .param("documentId", String.valueOf(grnId))
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andReturn();
        boolean reversed = false;
        for (JsonNode event : tree(eventsRes)) {
            if ("REVERSED".equals(event.get("action").asText())) {
                reversed = "Mis-keyed delivery note".equals(event.get("comment").asText());
            }
        }
        assertTrue(reversed);
        mvc.perform(get("/api/v1/audit-events")
                        .param("entityType", "GOODS_RECEIPT")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.action == 'GOODS_RECEIPT_REVERSED')]").exists());
    }

    @Test
    void uomConversionAndWarehouseScopeAreEnforced() throws Exception {
        Env env = setup();
        MvcResult cartonRes = mvc.perform(post("/api/v1/units-of-measure")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(Map.of("code", "CTN-" + env.suffix().substring(0, 4).toUpperCase(),
                                "name", "Carton", "dimension", "count", "conversionFactorToBase", 12))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conversionFactorToBase").value(12.0))
                .andReturn();
        long cartonUomId = tree(cartonRes).get("id").asLong();

        JsonNode po = createIssuedPo(env, env.procurement(), new BigDecimal("24"), new BigDecimal("500"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();

        MvcResult grnRes = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseA(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 2, "acceptedQuantity", 2, "rejectedQuantity", 0,
                                        "uomId", cartonUomId))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].baseQuantity").value(24.0))
                .andReturn();
        long grnId = tree(grnRes).get("id").asLong();
        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.store())
                        .header("Idempotency-Key", "M5-CARTON-" + env.suffix()))
                .andExpect(status().isOk());
        assertEquals(0, new BigDecimal("24").compareTo(balance(env.auditor(), env.warehouseA(), env.productId())));

        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.storeSecond())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseB(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 1, "acceptedQuantity", 1, "rejectedQuantity", 0,
                                        "uomId", cartonUomId))))))
                .andExpect(status().isConflict());

        JsonNode po2 = createIssuedPo(env, env.procurement(), new BigDecimal("12"), new BigDecimal("500"));
        long po2Id = po2.get("id").asLong();
        long po2LineId = po2.get("lines").get(0).get("id").asLong();
        MvcResult whBGrn2 = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.storeSecond())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", po2Id, "warehouseId", env.warehouseB(),
                                "lines", List.of(Map.of("purchaseOrderLineId", po2LineId,
                                        "deliveredQuantity", 1, "acceptedQuantity", 1, "rejectedQuantity", 0,
                                        "uomId", cartonUomId))))))
                .andExpect(status().isCreated()).andReturn();
        long whBGrnId = tree(whBGrn2).get("id").asLong();

        mvc.perform(get("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + whBGrnId + ")]").doesNotExist());
        mvc.perform(get("/api/v1/goods-receipts/" + whBGrnId)
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/reports/procurement/receipts")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + whBGrnId + ")]").doesNotExist());
        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", po2Id, "warehouseId", env.warehouseB(),
                                "lines", List.of(Map.of("purchaseOrderLineId", po2LineId,
                                        "deliveredQuantity", 1, "acceptedQuantity", 1, "rejectedQuantity", 0))))))
                .andExpect(status().isForbidden());
    }

    @Test
    void flywayHistoryAndProcurementConstraintsAreValidated() throws Exception {
        Env env = setup();
        assertEquals(14, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success = true", Integer.class));
        assertEquals("14", jdbc.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank DESC LIMIT 1",
                String.class));

        assertThrows(Exception.class, () -> jdbc.update(
                "UPDATE units_of_measure SET conversion_factor_to_base = 0 WHERE id = ?", env.baseUomId()));
        assertThrows(Exception.class, () -> jdbc.update(
                "INSERT INTO supplier_products (supplier_id, product_id, lead_time_days) VALUES (?, ?, -1)",
                env.supplierId(), env.productId()));

    }
}
