package com.bebone;

import com.bebone.inventory.InventoryDtos;
import com.bebone.inventory.StockMovement;
import com.bebone.locations.LocationDtos;
import com.bebone.locations.WarehouseAccess;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class StockOperationsIntegrationTest extends IntegrationTestBase {

    private record Env(String adminToken, String officerToken, String managerToken,
                       Long locationId, Long whMain, Long whDist, Long productId) {}

    private Env setupEnvironment() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String adminUser = "m4admin-" + suffix;
        String officerUser = "m4officer-" + suffix;
        String managerUser = "m4manager-" + suffix;
        String adminToken = createAdminAndLogin(adminUser);
        Long loc = createLocation(adminToken, "LIRA");
        Long whMain = createWarehouse(adminToken, loc, "MAIN", "Main Warehouse");
        Long whDist = createWarehouse(adminToken, loc, "DIST", "Distribution Warehouse");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "BEB-WINE-001", cat, uom);
        String officerId = createUser(officerUser, "OfficerPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, loc);
        createUser(managerUser, "ManagerPass123!", "GENERAL_MANAGER", UserRole.ScopeType.GLOBAL, null);
        assignAccess(adminToken, whMain, Long.valueOf(officerId), WarehouseAccess.AccessLevel.OPERATE);
        assignAccess(adminToken, whDist, Long.valueOf(officerId), WarehouseAccess.AccessLevel.OPERATE);
        return new Env(adminToken, login(officerUser, "OfficerPass123!"),
                login(managerUser, "ManagerPass123!"), loc, whMain, whDist, product);
    }

    private void assignAccess(String token, Long warehouseId, Long userId,
                              WarehouseAccess.AccessLevel level) throws Exception {
        mvc.perform(post("/api/v1/warehouses/" + warehouseId + "/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(userId, level))))
                .andExpect(status().isCreated());
    }

    private MvcResult postStock(String path, String token, Object body, String key) throws Exception {
        var builder = post(path).header("Authorization", "Bearer " + token)
                .contentType("application/json").content(json(body));
        if (key != null) builder.header("Idempotency-Key", key);
        return mvc.perform(builder).andReturn();
    }

    private InventoryDtos.StockMovementRequest movement(Long productId, Long warehouseId,
                                                       String quantity, String sourceRef, String reason) {
        return new InventoryDtos.StockMovementRequest(productId, warehouseId,
                new BigDecimal(quantity), sourceRef, reason, null);
    }

    private BigDecimal balance(String token, Long warehouseId, Long productId) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/inventory/balances")
                        .param("warehouseId", String.valueOf(warehouseId))
                        .param("productId", String.valueOf(productId))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        var items = tree(result).get("items");
        return items.isEmpty() ? BigDecimal.ZERO : items.get(0).get("quantityOnHand").decimalValue();
    }

    @Test
    void appendixADemonstrationScenarioReconcilesToLedger() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        String manager = env.managerToken();

        MvcResult receipt = postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "100", "OPENING-PO-001", "Opening receipt"), "demo-receipt");
        assertEquals(201, receipt.getResponse().getStatus());
        assertEquals("RCP", tree(receipt).get("reference").asText().substring(0, 3));
        assertEquals(0, new BigDecimal("100").compareTo(balance(officer, env.whMain(), env.productId())));

        mvc.perform(post("/api/v1/inventory/issues")
                        .header("Authorization", "Bearer " + officer)
                        .contentType("application/json")
                        .content(json(movement(env.productId(), env.whMain(), "15", "ISSUE-001", "Store issue"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityDelta").value(-15));
        assertEquals(0, new BigDecimal("85").compareTo(balance(officer, env.whMain(), env.productId())));

        MvcResult transfer = postStock("/api/v1/inventory/transfers", officer,
                new InventoryDtos.TransferRequest(env.whMain(), env.whDist(),
                        List.of(new InventoryDtos.TransferLineRequest(env.productId(), new BigDecimal("20"))),
                        "TRF-001", "Replenish distribution warehouse"), "demo-transfer");
        assertEquals(201, transfer.getResponse().getStatus());
        assertEquals(0, new BigDecimal("65").compareTo(balance(officer, env.whMain(), env.productId())));
        assertEquals(0, new BigDecimal("20").compareTo(balance(officer, env.whDist(), env.productId())));

        MvcResult rejected = postStock("/api/v1/inventory/issues", officer,
                movement(env.productId(), env.whMain(), "999", "ISSUE-BAD", "Over-issue"), null);
        assertEquals(409, rejected.getResponse().getStatus());
        assertEquals("INSUFFICIENT_STOCK", tree(rejected).get("code").asText());
        assertEquals(0, new BigDecimal("65").compareTo(balance(officer, env.whMain(), env.productId())));

        MvcResult adjustment = postStock("/api/v1/inventory/adjustments", manager,
                new InventoryDtos.AdjustmentRequest(env.productId(), env.whMain(), new BigDecimal("2"),
                        "ADJ-APPROVAL-1", "Cycle count correction approved by manager"), "demo-adjustment");
        assertEquals(201, adjustment.getResponse().getStatus());
        assertEquals(0, new BigDecimal("67").compareTo(balance(officer, env.whMain(), env.productId())));
        assertEquals("ADJ-APPROVAL-1", tree(adjustment).get("sourceReference").asText());
        assertTrue(tree(adjustment).get("createdByUsername").asText().startsWith("m4manager-"));
        assertEquals("Cycle count correction approved by manager", tree(adjustment).get("reason").asText());

        mvc.perform(get("/api/v1/reports/inventory/stock-on-hand")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.totalsByUom[0].totalQuantityOnHand").value(87));

        mvc.perform(get("/api/v1/reports/inventory/movement-history")
                        .param("size", "50")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));

        mvc.perform(get("/api/v1/inventory/reconciliation")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedBalances").value(2))
                .andExpect(jsonPath("$.discrepancyCount").value(0));

        mvc.perform(get("/api/v1/reports/inventory/stock-on-hand?format=csv")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"stock-on-hand.csv\""));
    }

    @Test
    void transferIsAtomicAndRejectsSameWarehouse() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "10", "PO-10", "Receipt"), null);

        mvc.perform(post("/api/v1/inventory/transfers")
                        .header("Authorization", "Bearer " + officer)
                        .contentType("application/json")
                        .content(json(new InventoryDtos.TransferRequest(env.whMain(), env.whMain(),
                                List.of(new InventoryDtos.TransferLineRequest(env.productId(), new BigDecimal("1"))),
                                null, "Same warehouse"))))
                .andExpect(status().isBadRequest());

        MvcResult failed = postStock("/api/v1/inventory/transfers", officer,
                new InventoryDtos.TransferRequest(env.whMain(), env.whDist(),
                        List.of(new InventoryDtos.TransferLineRequest(env.productId(), new BigDecimal("5")),
                                new InventoryDtos.TransferLineRequest(env.productId(), new BigDecimal("1"))),
                        null, "Duplicate product"), null);
        assertEquals(400, failed.getResponse().getStatus());

        MvcResult insufficient = postStock("/api/v1/inventory/transfers", officer,
                new InventoryDtos.TransferRequest(env.whMain(), env.whDist(),
                        List.of(new InventoryDtos.TransferLineRequest(env.productId(), new BigDecimal("9")),
                                new InventoryDtos.TransferLineRequest(createProduct(env.adminToken(),
                                        "BEB-WINE-002", createCategory(env.adminToken(), "WINE2"),
                                        createUnit(env.adminToken(), "CASE")), new BigDecimal("1"))),
                        "TRF-FAIL", "Should roll back"), null);
        assertEquals(409, insufficient.getResponse().getStatus());
        assertEquals("INSUFFICIENT_STOCK", tree(insufficient).get("code").asText());

        assertEquals(0, new BigDecimal("10").compareTo(balance(officer, env.whMain(), env.productId())));
        assertEquals(0, BigDecimal.ZERO.compareTo(balance(officer, env.whDist(), env.productId())));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM stock_transfers", Integer.class));
    }

    @Test
    void returnsDistinguishSellableFromQuarantinedStock() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "10", "RCP-1", "Opening"), null);

        MvcResult sellable = postStock("/api/v1/inventory/returns", officer,
                new InventoryDtos.ReturnRequest(env.productId(), env.whMain(), new BigDecimal("3"),
                        InventoryDtos.ReturnRequest.ReturnCondition.SELLABLE, "RET-1", "Unopened return"), null);
        assertEquals(201, sellable.getResponse().getStatus());
        assertEquals("POSTED", tree(sellable).get("status").asText());
        assertEquals(0, new BigDecimal("13").compareTo(balance(officer, env.whMain(), env.productId())));

        MvcResult damaged = postStock("/api/v1/inventory/returns", officer,
                new InventoryDtos.ReturnRequest(env.productId(), env.whMain(), new BigDecimal("2"),
                        InventoryDtos.ReturnRequest.ReturnCondition.DAMAGED, "RET-2", "Broken bottles"), null);
        assertEquals(201, damaged.getResponse().getStatus());
        assertEquals("QUARANTINED", tree(damaged).get("status").asText());
        assertEquals("DAMAGED", tree(damaged).get("disposition").asText());
        assertEquals(0, new BigDecimal("13").compareTo(balance(officer, env.whMain(), env.productId())));

        mvc.perform(get("/api/v1/inventory/reconciliation").header("Authorization", "Bearer " + officer))
                .andExpect(jsonPath("$.discrepancyCount").value(0));
    }

    @Test
    void postedMovementsAreImmutableAndReversalAppendsOppositeEntry() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        MvcResult receipt = postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "20", "RCP-REV", "Opening"), null);
        long movementId = tree(receipt).get("id").asLong();

        assertThrows(Exception.class, () -> jdbc.update(
                "UPDATE stock_movements SET reason = 'tampered' WHERE id = ?", movementId));
        assertThrows(Exception.class, () -> jdbc.update(
                "DELETE FROM stock_movements WHERE id = ?", movementId));
        assertEquals("Opening", jdbc.queryForObject(
                "SELECT reason FROM stock_movements WHERE id = ?", String.class, movementId));

        MvcResult reversal = postStock("/api/v1/inventory/movements/" + movementId + "/reverse",
                env.managerToken(), new InventoryDtos.ReversalRequest("Posting error corrected", "REV-1"), "rev-1");
        assertEquals(201, reversal.getResponse().getStatus());
        assertEquals("REVERSAL", tree(reversal).get("movementType").asText());
        assertEquals(-20, tree(reversal).get("quantityDelta").asInt());
        assertEquals(movementId, tree(reversal).get("reversalOfId").asLong());
        assertEquals(0, BigDecimal.ZERO.compareTo(balance(officer, env.whMain(), env.productId())));

        MvcResult secondReversal = postStock("/api/v1/inventory/movements/" + movementId + "/reverse",
                env.managerToken(), new InventoryDtos.ReversalRequest("Attempt duplicate", "REV-2"), null);
        assertEquals(409, secondReversal.getResponse().getStatus());

        mvc.perform(get("/api/v1/inventory/movements/" + movementId)
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").value("Opening"));
    }

    @Test
    void stockCountLifecyclePostsApprovedVariancesOnly() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "25", "RCP-CNT", "Opening"), null);

        MvcResult created = postStock("/api/v1/inventory/counts", officer,
                new InventoryDtos.CreateCountRequest(env.whMain(), null, "CNT-REF", "Quarterly count",
                        List.of(new InventoryDtos.CountLineRequest(env.productId(), new BigDecimal("22")))), "count-1");
        assertEquals(201, created.getResponse().getStatus());
        assertEquals("DRAFT", tree(created).get("status").asText());
        assertEquals(25, tree(created).get("lines").get(0).get("expectedQuantity").asInt());
        assertEquals(-3, tree(created).get("lines").get(0).get("varianceQuantity").asInt());
        long countId = tree(created).get("id").asLong();

        MvcResult prematurePost = postStock("/api/v1/inventory/counts/" + countId + "/post",
                env.managerToken(), Map.of(), null);
        assertEquals(409, prematurePost.getResponse().getStatus());

        mvc.perform(post("/api/v1/inventory/counts/" + countId + "/submit")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        MvcResult posted = postStock("/api/v1/inventory/counts/" + countId + "/post",
                env.managerToken(), Map.of(), "count-post-1");
        assertEquals(200, posted.getResponse().getStatus());
        assertEquals("POSTED", tree(posted).get("status").asText());
        assertFalse(tree(posted).get("lines").get(0).get("postedMovementId").isNull());
        assertEquals(0, new BigDecimal("22").compareTo(balance(officer, env.whMain(), env.productId())));

        mvc.perform(get("/api/v1/inventory/reconciliation").header("Authorization", "Bearer " + officer))
                .andExpect(jsonPath("$.discrepancyCount").value(0));
    }

    @Test
    void idempotencyKeyPreventsDuplicatePosting() throws Exception {
        Env env = setupEnvironment();
        var request = movement(env.productId(), env.whMain(), "50", "PO-DUP", "Opening");
        MvcResult first = postStock("/api/v1/inventory/receipts", env.officerToken(), request, "key-123");
        assertEquals(201, first.getResponse().getStatus());

        MvcResult replay = postStock("/api/v1/inventory/receipts", env.officerToken(), request, "key-123");
        assertEquals(409, replay.getResponse().getStatus());
        assertEquals("CONFLICT", tree(replay).get("code").asText());
        assertTrue(tree(replay).get("message").asText().contains(tree(first).get("reference").asText()));

        MvcResult differentPayload = postStock("/api/v1/inventory/receipts", env.officerToken(),
                movement(env.productId(), env.whMain(), "60", "PO-DUP", "Opening"), "key-123");
        assertEquals(409, differentPayload.getResponse().getStatus());

        assertEquals(0, new BigDecimal("50").compareTo(balance(env.officerToken(), env.whMain(), env.productId())));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class));
    }

    @Test
    void lowStockThresholdIsConfigurablePerWarehouseAndReported() throws Exception {
        Env env = setupEnvironment();
        String officer = env.officerToken();
        postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whMain(), "30", "RCP-LOW", "Opening"), null);
        postStock("/api/v1/inventory/receipts", officer,
                movement(env.productId(), env.whDist(), "30", "RCP-LOW-2", "Opening"), null);

        mvc.perform(put("/api/v1/warehouses/" + env.whMain() + "/products/" + env.productId()
                        + "/low-stock-threshold")
                        .header("Authorization", "Bearer " + env.adminToken())
                        .contentType("application/json")
                        .content(json(new InventoryDtos.ThresholdRequest(new BigDecimal("35")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowStockThreshold").value(35));

        MvcResult report = mvc.perform(get("/api/v1/reports/inventory/low-stock")
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, tree(report).size());
        assertEquals(env.whMain().intValue(), tree(report).get(0).get("warehouseId").asInt());
    }

    @Test
    void auditEventsCaptureActorReferenceAndReasonForPosting() throws Exception {
        Env env = setupEnvironment();
        postStock("/api/v1/inventory/receipts", env.officerToken(),
                movement(env.productId(), env.whMain(), "12", "AUDIT-PO-9", "Supplier delivery"), "audit-key");

        MvcResult events = mvc.perform(get("/api/v1/audit-events")
                        .param("action", "STOCK_MOVEMENT_POSTED")
                        .header("Authorization", "Bearer " + env.adminToken()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, tree(events).get("totalElements").asInt());
        var event = tree(events).get("items").get(0);
        assertTrue(event.get("actorUsername").asText().startsWith("m4officer-"));
        assertEquals("STOCK_MOVEMENT", event.get("entityType").asText());
        assertTrue(event.get("beforeAfterSummary").toString().contains("AUDIT-PO-9"));
        assertTrue(event.get("beforeAfterSummary").toString().contains("Supplier delivery"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM inventory_operations WHERE idempotency_key = 'audit-key'",
                Integer.class));
    }
}
