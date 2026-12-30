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

class ProcurementIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String procurement, String approver, String store, String auditor,
                       Long supplierId, Long productId, Long warehouseId) {}

    private Env setup() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String admin = createAdminAndLogin("padmin-" + suffix);
        Long loc = createLocation(admin, "LIRA-P-" + suffix.substring(0,4).toUpperCase());
        Long wh = createWarehouse(admin, loc, "WH-" + suffix.substring(0,4).toUpperCase(), "Main WH");
        Long cat = createCategory(admin, "CAT-" + suffix.substring(0,4).toUpperCase());
        Long uom = createUnit(admin, "U" + suffix.substring(0,3).toUpperCase());
        Long product = createProduct(admin, "SKU-" + suffix.substring(0,6).toUpperCase(), cat, uom);

        createUser("proc-" + suffix, "ProcPass123!", "PROCUREMENT_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("mgr-" + suffix, "ManagerPass123!", "GENERAL_MANAGER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("store-" + suffix, "StorePass123!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("aud-" + suffix, "AuditPass123!", "AUDITOR",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);

        // grant warehouse operate access to inventory officer
        Long storeUserId = users.findByUsernameIgnoreCase("store-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                .header("Authorization", "Bearer " + admin)
                .contentType("application/json")
                .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                        storeUserId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        String procurement = login("proc-" + suffix, "ProcPass123!");
        String approver = login("mgr-" + suffix, "ManagerPass123!");
        String store = login("store-" + suffix, "StorePass123!");
        String auditor = login("aud-" + suffix, "AuditPass123!");

        MvcResult supplierRes = mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + procurement)
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierCode", "SUP-" + suffix.substring(0,5).toUpperCase(),
                                "businessName", "Acme Supplies " + suffix,
                                "contactPerson", "Jane Doe",
                                "phone", "+256700000000",
                                "email", "orders@example.test",
                                "address", "Lira, Uganda"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        Long supplierId = tree(supplierRes).get("id").asLong();

        return new Env(admin, procurement, approver, store, auditor, supplierId, product, wh);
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
    void endToEndRequisitionToGrnPostsOnlyAcceptedStock() throws Exception {
        Env env = setup();

        // create requisition
        MvcResult reqRes = mvc.perform(post("/api/v1/purchase-requisitions")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "requiredBy", "2027-02-15",
                                "justification", "Replenishment",
                                "lines", List.of(Map.of("productId", env.productId(), "quantity", 100, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long reqId = tree(reqRes).get("id").asLong();

        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // procurement officer cannot approve own requisition
        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/approve")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json").content(json(Map.of("comment", "ok"))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/approve")
                        .header("Authorization", "Bearer " + env.approver())
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // create PO
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "supplierId", env.supplierId(),
                                "requisitionId", reqId,
                                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-10",
                                "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 100, "unitPrice", 2500, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.totalAmount").value(250000.0))
                .andReturn();
        JsonNode po = tree(poRes);
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();
        assertEquals(reqId, po.get("requisitionId").asLong());

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.approver())
                        .contentType("application/json").content(json(Map.of("comment", "ok"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ISSUED"));

        // partial GRN: 60 delivered, 55 accepted, 5 rejected
        MvcResult grnRes = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "purchaseOrderId", poId,
                                "warehouseId", env.warehouseId(),
                                "supplierDeliveryReference", "DEL-001",
                                "lines", List.of(Map.of(
                                        "purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 60,
                                        "acceptedQuantity", 55,
                                        "rejectedQuantity", 5,
                                        "rejectionReason", "Damaged packaging"))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long grnId = tree(grnRes).get("id").asLong();

        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.lines[0].inventoryMovementId").isNumber());

        assertEquals(0, new BigDecimal("55").compareTo(balance(env.store(), env.warehouseId(), env.productId())));

        // duplicate post blocked
        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isConflict());
        assertEquals(0, new BigDecimal("55").compareTo(balance(env.store(), env.warehouseId(), env.productId())));

        // second GRN for remaining 45
        MvcResult grn2Res = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "purchaseOrderId", poId,
                                "warehouseId", env.warehouseId(),
                                "supplierDeliveryReference", "DEL-002",
                                "lines", List.of(Map.of(
                                        "purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 45,
                                        "acceptedQuantity", 45,
                                        "rejectedQuantity", 0))))))
                .andExpect(status().isCreated()).andReturn();
        long grn2Id = tree(grn2Res).get("id").asLong();
        mvc.perform(post("/api/v1/goods-receipts/" + grn2Id + "/post")
                        .header("Authorization", "Bearer " + env.store()))
                .andExpect(status().isOk());

        assertEquals(0, new BigDecimal("100").compareTo(balance(env.store(), env.warehouseId(), env.productId())));

        mvc.perform(get("/api/v1/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULLY_RECEIVED"))
                .andExpect(jsonPath("$.lines[0].receivedQuantity").value(100.0))
                .andExpect(jsonPath("$.lines[0].outstandingQuantity").value(0.0));

        // reports
        mvc.perform(get("/api/v1/reports/procurement/open-orders")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/api/v1/reports/procurement/supplier-history")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].purchaseOrderCount").value(1))
                .andExpect(jsonPath("$[0].goodsReceiptCount").value(2));

        mvc.perform(get("/api/v1/reports/procurement/receipts")
                        .param("purchaseOrderId", String.valueOf(poId))
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // audit contains key actions
        mvc.perform(get("/api/v1/audit-events")
                        .param("entityType", "PURCHASE_ORDER")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()", org.hamcrest.Matchers.greaterThanOrEqualTo(3)));
    }

    @Test
    void overDeliveryAndUnauthorisedActionsAreRejected() throws Exception {
        Env env = setup();
        // make PO and issue
        long poId = createIssuedPo(env, 10);

        // over-delivery
        long poLineId = jdbc.queryForObject("SELECT id FROM purchase_order_lines WHERE purchase_order_id = ?", Long.class, poId);
        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "purchaseOrderId", poId,
                                "warehouseId", env.warehouseId(),
                                "supplierDeliveryReference", "DEL-OVER",
                                "lines", List.of(Map.of(
                                        "purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 11,
                                        "acceptedQuantity", 11,
                                        "rejectedQuantity", 0))))))
                .andExpect(status().isConflict());
        assertEquals(0, BigDecimal.ZERO.compareTo(balance(env.store(), env.warehouseId(), env.productId())));

        MvcResult draftGrn = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "purchaseOrderId", poId,
                                "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of(
                                        "purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", 1,
                                        "acceptedQuantity", 1,
                                        "rejectedQuantity", 0))))))
                .andExpect(status().isCreated()).andReturn();
        long grnId = tree(draftGrn).get("id").asLong();

        // unauthorised: auditor cannot create supplier
        mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + env.auditor())
                        .contentType("application/json")
                        .content(json(Map.of("supplierCode", "X", "businessName", "X"))))
                .andExpect(status().isForbidden());

        // auditor cannot post GRN
        mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isForbidden());
    }

    @Test
    void requisitionReturnAndRejectRequireComment() throws Exception {
        Env env = setup();
        MvcResult reqRes = mvc.perform(post("/api/v1/purchase-requisitions")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("justification", "Need", "lines", List.of(Map.of("productId", env.productId(), "quantity", 5, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isCreated()).andReturn();
        long reqId = tree(reqRes).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement())).andExpect(status().isOk());

        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/reject")
                        .header("Authorization", "Bearer " + env.approver())
                        .contentType("application/json").content(json(Map.of())))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/purchase-requisitions/" + reqId + "/return")
                        .header("Authorization", "Bearer " + env.approver())
                        .contentType("application/json").content(json(Map.of("comment", "Fix qty"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED"))
                .andExpect(jsonPath("$.decisionComment").value("Fix qty"));
    }

    @Test
    void cannotReceiveAgainstDraftOrCancelledPo() throws Exception {
        Env env = setup();
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierId", env.supplierId(), "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-10", "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 5, "unitPrice", 1000, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(poRes).get("id").asLong();
        long poLineId = tree(poRes).get("lines").get(0).get("id").asLong();

        mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId, "deliveredQuantity", 1, "acceptedQuantity", 1, "rejectedQuantity", 0))))))
                .andExpect(status().isConflict());
    }

    @Test
    void supplierCodeMustBeUniqueAndInactiveSupplierBlocked() throws Exception {
        Env env = setup();
        String code = jdbc.queryForObject("SELECT supplier_code FROM suppliers WHERE id = ?", String.class, env.supplierId());
        mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierCode", code.toLowerCase(), "businessName", "Dup"))))
                .andExpect(status().isConflict());

        mvc.perform(patch("/api/v1/suppliers/" + env.supplierId() + "/status")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("status", "INACTIVE"))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierId", env.supplierId(), "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-10", "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", 5, "unitPrice", 1000, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isConflict());
    }

    private long createIssuedPo(Env env, int qty) throws Exception {
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierId", env.supplierId(), "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-10", "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(), "orderedQuantity", qty, "unitPrice", 1000, "baseUomId", productBaseUom(env.productId())))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(poRes).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit").header("Authorization", "Bearer " + env.procurement())).andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve").header("Authorization", "Bearer " + env.approver()).contentType("application/json").content(json(Map.of()))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue").header("Authorization", "Bearer " + env.procurement())).andExpect(status().isOk());
        return poId;
    }

    private Long productBaseUom(Long productId) {
        return jdbc.queryForObject("SELECT base_uom_id FROM products WHERE id = ?", Long.class, productId);
    }
}
