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

class DistributionIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String salesOfficer, String salesManager, String warehouseOfficer,
                       String auditor, Long locationId, Long warehouseId, Long catId, Long uomId,
                       Long productA, Long productB, Long customerId, Long priceListId) {}

    private Env setup() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String admin = createAdminAndLogin("d7adm-" + suffix);
        Long loc = createLocation(admin, "DL-" + suffix);
        Long wh = createWarehouse(admin, loc, "DW-" + suffix, "Distribution WH");
        Long cat = createCategory(admin, "DC-" + suffix);
        Long uom = createUnit(admin, "D" + suffix);
        Long pA = createProduct(admin, "D-A-" + suffix, cat, uom);
        Long pB = createProduct(admin, "D-B-" + suffix, cat, uom);

        createUser("d7so-" + suffix, "SalesPass123!", "SALES_OFFICER", com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("d7sm-" + suffix, "MgrPass12345!", "SALES_MANAGER", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("d7wh-" + suffix, "WhPass12345!", "INVENTORY_OFFICER", com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        createUser("d7au-" + suffix, "AuditPass123!", "AUDITOR", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        Long whUserId = users.findByUsernameIgnoreCase("d7wh-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                whUserId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        String so = login("d7so-" + suffix, "SalesPass123!");
        String sm = login("d7sm-" + suffix, "MgrPass12345!");
        String wo = login("d7wh-" + suffix, "WhPass12345!");
        String au = login("d7au-" + suffix, "AuditPass123!");

        MvcResult cust = mvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + so)
                        .contentType("application/json")
                        .content(json(Map.of("customerCode", "DC-" + suffix, "name", "Dist Customer " + suffix,
                                "customerType", "BUSINESS"))))
                .andExpect(status().isCreated()).andReturn();
        Long customerId = tree(cust).get("id").asLong();

        MvcResult pl = mvc.perform(post("/api/v1/price-lists")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "DPL-" + suffix, "name", "Dist Price List",
                                "currencyCode", "UGX", "validFrom", "2026-01-01", "validTo", "2027-12-31"))))
                .andExpect(status().isCreated()).andReturn();
        Long priceListId = tree(pl).get("id").asLong();
        for (Long pid : List.of(pA, pB)) {
            mvc.perform(post("/api/v1/price-lists/" + priceListId + "/items")
                            .header("Authorization", "Bearer " + admin)
                            .contentType("application/json")
                            .content(json(Map.of("productId", pid, "unitPrice", 5000, "validFrom", "2026-01-01"))))
                    .andExpect(status().isCreated());
        }

        seedReceipt(wo, wh, pA, uom, "100", "SEED-A-" + suffix);
        seedReceipt(wo, wh, pB, uom, "100", "SEED-B-" + suffix);

        return new Env(admin, so, sm, wo, au, loc, wh, cat, uom, pA, pB, customerId, priceListId);
    }

    private void seedReceipt(String token, Long wh, Long product, Long uom, String qty, String ref) throws Exception {
        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", ref)
                        .contentType("application/json")
                        .content(json(Map.of("productId", product, "warehouseId", wh, "quantity", new BigDecimal(qty),
                                "sourceReference", ref, "reason", "Seed stock", "uomId", uom))))
                .andExpect(status().isCreated());
    }

    private Long createApprovedOrder(Env env, int qtyA, int qtyB) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + env.salesOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("customerId", env.customerId(), "warehouseId", env.warehouseId(),
                                "priceListId", env.priceListId(), "orderDate", "2026-12-30", "currencyCode", "UGX",
                                "lines", List.of(
                                        Map.of("productId", env.productA(), "orderedQuantity", qtyA, "unitOfMeasureId", env.uomId(), "unitPrice", 5000),
                                        Map.of("productId", env.productB(), "orderedQuantity", qtyB, "unitOfMeasureId", env.uomId(), "unitPrice", 5000))))))
                .andExpect(status().isCreated()).andReturn();
        long id = tree(res).get("id").asLong();
        mvc.perform(post("/api/v1/sales-orders/" + id + "/submit")
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/sales-orders/" + id + "/approve")
                        .header("Authorization", "Bearer " + env.salesManager())
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        return id;
    }

    @Test
    void endToEndDistributionWorkflowWithIdempotencyAndLedgerReconciliation() throws Exception {
        Env env = setup();
        long orderId = createApprovedOrder(env, 10, 10);
        // reload order lines
        MvcResult orderRes = mvc.perform(get("/api/v1/sales-orders/" + orderId)
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk()).andReturn();
        long lineA = tree(orderRes).get("lines").get(0).get("id").asLong();
        long lineB = tree(orderRes).get("lines").get(1).get("id").asLong();

        // 1. Create fulfilment task
        MvcResult taskRes = mvc.perform(post("/api/v1/fulfilment/tasks")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "notes", "Demo fulfilment",
                                "lines", List.of(
                                        Map.of("salesOrderLineId", lineA, "requestedQuantity", 10),
                                        Map.of("salesOrderLineId", lineB, "requestedQuantity", 10))))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING")).andReturn();
        long taskId = tree(taskRes).get("id").asLong();
        long taskLineA = tree(taskRes).get("lines").get(0).get("id").asLong();
        long taskLineB = tree(taskRes).get("lines").get(1).get("id").asLong();

        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/release")
                        .header("Authorization", "Bearer " + env.warehouseOfficer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RELEASED"));

        // 2. Picking: line A fully picked, line B short-picked (8 picked, 2 shortage)
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/pick")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(
                                Map.of("fulfilmentTaskLineId", taskLineA, "pickedQuantity", 10, "shortageQuantity", 0),
                                Map.of("fulfilmentTaskLineId", taskLineB, "pickedQuantity", 8, "shortageQuantity", 2))))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARTIALLY_PICKED"));

        // over-pick rejected
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/pick")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(
                                Map.of("fulfilmentTaskLineId", taskLineA, "pickedQuantity", 1, "shortageQuantity", 0))))))
                .andExpect(status().isConflict());

        // 3. Packing
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/pack")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(
                                Map.of("fulfilmentTaskLineId", taskLineA, "packedQuantity", 10),
                                Map.of("fulfilmentTaskLineId", taskLineB, "packedQuantity", 8))))))
                .andExpect(status().isOk());

        // 4. Create consignment for picked quantities
        MvcResult conRes = mvc.perform(post("/api/v1/consignments")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "fulfilmentTaskId", taskId, "carrierName", "BEB Fleet", "vehicleReference", "UG-1234",
                                "driverName", "Driver One", "lines", List.of(
                                        Map.of("salesOrderLineId", lineA, "fulfilmentTaskLineId", taskLineA, "quantity", 10),
                                        Map.of("salesOrderLineId", lineB, "fulfilmentTaskLineId", taskLineB, "quantity", 8))))))
                .andExpect(status().isCreated()).andReturn();
        long consignmentId = tree(conRes).get("id").asLong();
        long conLineA = tree(conRes).get("lines").get(0).get("id").asLong();
        long conLineB = tree(conRes).get("lines").get(1).get("id").asLong();

        // 5. Dispatch (with idempotency key) -> exactly one ledger ISSUE per line
        String key = "dispatch-" + consignmentId;
        mvc.perform(post("/api/v1/consignments/" + consignmentId + "/dispatch")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .header("Idempotency-Key", key)
                        .contentType("application/json")
                        .content(json(Map.of("dispatchReference", "DSP-" + consignmentId))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISPATCHED"));

        // retry same key must return 200 and not issue stock again
        mvc.perform(post("/api/v1/consignments/" + consignmentId + "/dispatch")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .header("Idempotency-Key", key)
                        .contentType("application/json")
                        .content(json(Map.of("dispatchReference", "DSP-" + consignmentId))))
                .andExpect(status().isOk());

        // verify exactly 2 ISSUE movements for this consignment
        MvcResult movRes = mvc.perform(get("/api/v1/inventory/movements")
                        .param("movementType", "ISSUE")
                        .param("sourceReference", "DSP-" + consignmentId)
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andReturn();
        assertEquals(2, tree(movRes).get("totalElements").asInt());

        // stock balances: product A 90, product B 92
        assertEquals(0, new BigDecimal("90").compareTo(balance(env.warehouseOfficer(), env.warehouseId(), env.productA())));
        assertEquals(0, new BigDecimal("92").compareTo(balance(env.warehouseOfficer(), env.warehouseId(), env.productB())));

        // sales order status should now be PARTIALLY_FULFILLED
        mvc.perform(get("/api/v1/sales-orders/" + orderId).header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARTIALLY_FULFILLED"));

        // 6. Partial delivery with exception reason and POD
        MvcResult attemptRes = mvc.perform(post("/api/v1/consignments/" + consignmentId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("status", "PARTIAL", "outcomeNotes", "Customer received part",
                                "failureReason", "Customer storage full", "recipientName", "Jane Doe",
                                "lines", List.of(
                                        Map.of("consignmentLineId", conLineA, "deliveredQuantity", 10, "undeliveredQuantity", 0),
                                        Map.of("consignmentLineId", conLineB, "deliveredQuantity", 5, "undeliveredQuantity", 3)),
                                "proofOfDelivery", Map.of("evidenceType", "PAPER_SIGNATURE",
                                        "evidenceReference", "POD-REF-SECURE-" + consignmentId, "recipientName", "Jane Doe")))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PARTIAL"))
                .andExpect(jsonPath("$.proofOfDelivery.evidenceReference").value("POD-REF-SECURE-" + consignmentId))
                .andReturn();
        long attemptId = tree(attemptRes).get("id").asLong();

        // 7. Later attempt for remaining 3 units -> SUCCESSFUL
        mvc.perform(post("/api/v1/consignments/" + consignmentId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("status", "SUCCESSFUL", "recipientName", "Jane Doe",
                                "lines", List.of(Map.of("consignmentLineId", conLineB, "deliveredQuantity", 3, "undeliveredQuantity", 0))))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUCCESSFUL"));
        mvc.perform(get("/api/v1/consignments/" + consignmentId)
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
        mvc.perform(get("/api/v1/consignments/" + consignmentId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));

        // 8. Customer return case: receive 4 of product A, inspect 2 restock + 2 quarantine, post restock only
        MvcResult returnRes = mvc.perform(post("/api/v1/returns")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "consignmentId", consignmentId,
                                "warehouseId", env.warehouseId(), "reason", "Customer returned unopened and damaged units",
                                "lines", List.of(Map.of("salesOrderLineId", lineA, "consignmentLineId", conLineA,
                                        "productId", env.productA(), "unitOfMeasureId", env.uomId(), "requestedQuantity", 4))))))
                .andExpect(status().isCreated()).andReturn();
        long returnId = tree(returnRes).get("id").asLong();
        long returnLineId = tree(returnRes).get("lines").get(0).get("id").asLong();

        mvc.perform(post("/api/v1/returns/" + returnId + "/receive")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(Map.of("returnCaseLineId", returnLineId, "receivedQuantity", 4))))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"));

        // stock must NOT increase on receipt
        assertEquals(0, new BigDecimal("90").compareTo(balance(env.warehouseOfficer(), env.warehouseId(), env.productA())));

        mvc.perform(post("/api/v1/returns/" + returnId + "/inspect")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(Map.of("returnCaseLineId", returnLineId,
                                "inspectedQuantity", 4, "disposition", "RESTOCK", "approvedRestockQuantity", 2,
                                "conditionNotes", "2 sellable, 2 damaged"))))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/returns/" + returnId + "/post")
                        .header("Authorization", "Bearer " + env.admin())
                        .header("Idempotency-Key", "return-post-" + returnId))
                .andExpect(status().isOk());

        // retry must not restock again
        mvc.perform(post("/api/v1/returns/" + returnId + "/post")
                        .header("Authorization", "Bearer " + env.admin())
                        .header("Idempotency-Key", "return-post-" + returnId))
                .andExpect(status().isOk());

        assertEquals(0, new BigDecimal("92").compareTo(balance(env.warehouseOfficer(), env.warehouseId(), env.productA())));

        mvc.perform(post("/api/v1/returns/" + returnId + "/close")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json").content(json(Map.of("reason", "Processed"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));

        // 9. Reports
        mvc.perform(get("/api/v1/reports/distribution/dispatches")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].consignmentNumber").exists());
        mvc.perform(get("/api/v1/reports/distribution/exceptions")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].type").exists());
        mvc.perform(get("/api/v1/reports/distribution/returns")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].postedRestockQuantity").value(2.0));
    }

    @Test
    void enforcesRoleWarehouseScopeAndQuantityControls() throws Exception {
        Env env = setup();
        long orderId = createApprovedOrder(env, 10, 10);
        MvcResult orderRes = mvc.perform(get("/api/v1/sales-orders/" + orderId)
                        .header("Authorization", "Bearer " + env.salesOfficer()))
                .andExpect(status().isOk()).andReturn();
        long lineA = tree(orderRes).get("lines").get(0).get("id").asLong();
        long lineB = tree(orderRes).get("lines").get(1).get("id").asLong();

        // Sales officer cannot create fulfilment task
        mvc.perform(post("/api/v1/fulfilment/tasks")
                        .header("Authorization", "Bearer " + env.salesOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of("salesOrderLineId", lineA, "requestedQuantity", 10))))))
                .andExpect(status().isForbidden());

        // Task over-allocation rejected
        mvc.perform(post("/api/v1/fulfilment/tasks")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of("salesOrderLineId", lineA, "requestedQuantity", 11))))))
                .andExpect(status().isConflict());

        MvcResult taskRes = mvc.perform(post("/api/v1/fulfilment/tasks")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of("salesOrderLineId", lineA, "requestedQuantity", 10),
                                        Map.of("salesOrderLineId", lineB, "requestedQuantity", 10))))))
                .andExpect(status().isCreated()).andReturn();
        long taskId = tree(taskRes).get("id").asLong();
        long tla = tree(taskRes).get("lines").get(0).get("id").asLong();
        long tlb = tree(taskRes).get("lines").get(1).get("id").asLong();

        // auditor read-only cannot release
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/release")
                        .header("Authorization", "Bearer " + env.auditor()))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/release")
                        .header("Authorization", "Bearer " + env.warehouseOfficer()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/pick")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(
                                Map.of("fulfilmentTaskLineId", tla, "pickedQuantity", 10, "shortageQuantity", 0),
                                Map.of("fulfilmentTaskLineId", tlb, "pickedQuantity", 10, "shortageQuantity", 0))))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/fulfilment/tasks/" + taskId + "/pack")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("lines", List.of(
                                Map.of("fulfilmentTaskLineId", tla, "packedQuantity", 10),
                                Map.of("fulfilmentTaskLineId", tlb, "packedQuantity", 10))))))
                .andExpect(status().isOk());

        MvcResult conRes = mvc.perform(post("/api/v1/consignments")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("salesOrderId", orderId, "warehouseId", env.warehouseId(),
                                "fulfilmentTaskId", taskId,
                                "lines", List.of(Map.of("salesOrderLineId", lineA, "fulfilmentTaskLineId", tla, "quantity", 10))))))
                .andExpect(status().isCreated()).andReturn();
        long conId = tree(conRes).get("id").asLong();

        // wrong warehouse access blocked
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Long otherLoc = createLocation(env.admin(), "OL-" + suffix);
        Long otherWh = createWarehouse(env.admin(), otherLoc, "OW-" + suffix, "Other WH");
        createUser("d7ow-" + suffix, "OtherPass123!", "INVENTORY_OFFICER", com.bebone.users.UserRole.ScopeType.LOCATION, otherLoc);
        Long otherUid = users.findByUsernameIgnoreCase("d7ow-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + otherWh + "/users")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                otherUid, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());
        String otherToken = login("d7ow-" + suffix, "OtherPass123!");
        mvc.perform(get("/api/v1/consignments/" + conId).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/consignments/" + conId + "/dispatch").header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isForbidden());

        // dispatch succeeded by authorised officer
        mvc.perform(post("/api/v1/consignments/" + conId + "/dispatch")
                        .header("Authorization", "Bearer " + env.warehouseOfficer()))
                .andExpect(status().isOk());

        // over-delivery rejected
        long conLineA = tree(conRes).get("lines").get(0).get("id").asLong();
        mvc.perform(post("/api/v1/consignments/" + conId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("status", "PARTIAL",
                                "lines", List.of(Map.of("consignmentLineId", conLineA, "deliveredQuantity", 11, "undeliveredQuantity", 0))))))
                .andExpect(status().isConflict());

        // failed delivery requires reason
        mvc.perform(post("/api/v1/consignments/" + conId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("status", "FAILED",
                                "lines", List.of(Map.of("consignmentLineId", conLineA, "deliveredQuantity", 0, "undeliveredQuantity", 10))))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/consignments/" + conId + "/delivery-attempts")
                        .header("Authorization", "Bearer " + env.warehouseOfficer())
                        .contentType("application/json")
                        .content(json(Map.of("status", "REFUSED", "failureReason", "Customer refused damaged goods",
                                "lines", List.of(Map.of("consignmentLineId", conLineA, "deliveredQuantity", 0, "undeliveredQuantity", 10))))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("REFUSED"));
    }

    private BigDecimal balance(String token, Long wh, Long product) throws Exception {
        MvcResult res = mvc.perform(get("/api/v1/inventory/balances")
                        .param("warehouseId", String.valueOf(wh))
                        .param("productId", String.valueOf(product))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        JsonNode items = tree(res).get("items");
        return items.isEmpty() ? BigDecimal.ZERO : items.get(0).get("quantityOnHand").decimalValue();
    }
}
