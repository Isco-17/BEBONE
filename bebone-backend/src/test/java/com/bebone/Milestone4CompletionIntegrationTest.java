package com.bebone;

import com.bebone.catalog.InventoryUomService;
import com.bebone.catalog.Product;
import com.bebone.catalog.ProductRequest;
import com.bebone.catalog.UnitOfMeasureDtos;
import com.bebone.inventory.InventoryDtos;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class Milestone4CompletionIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String officer, String manager, Long locationA,
                       Long locationB, Long whMain, Long whDist, Long category, Long unit) {}

    private Env setup(String suffix) throws Exception {
        String admin = createAdminAndLogin("m4c" + suffix + "admin");
        Long locA = createLocation(admin, "M4A-" + suffix);
        Long locB = createLocation(admin, "M4B-" + suffix);
        Long whMain = createWarehouse(admin, locA, "M4MAIN-" + suffix, "Main " + suffix);
        Long whDist = createWarehouse(admin, locB, "M4DIST-" + suffix, "Dist " + suffix);
        Long category = createCategory(admin, "M4CAT-" + suffix);
        Long unit = createUnit(admin, "M4U-" + suffix);
        createUser("m4c" + suffix + "officer", "OfficerPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.GLOBAL, null);
        createUser("m4c" + suffix + "mgr", "ManagerPass123!", "GENERAL_MANAGER",
                UserRole.ScopeType.GLOBAL, null);
        return new Env(admin, login("m4c" + suffix + "officer", "OfficerPass123!"),
                login("m4c" + suffix + "mgr", "ManagerPass123!"),
                locA, locB, whMain, whDist, category, unit);
    }

    private Long createProduct(String token, String sku, Long categoryId, Long uomId,
                               Product.TrackingPolicy policy, BigDecimal threshold) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new ProductRequest(sku, "Product " + sku, "M4 test product",
                                categoryId, uomId, policy, threshold))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    private Long createUnit(String token, String code, String dimension, BigDecimal factor) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/units-of-measure")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new UnitOfMeasureDtos.CreateUnitRequest(code, "Unit " + code, dimension, factor))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    private MvcResult postJson(String path, String token, Object request) throws Exception {
        return mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(request)))
                .andReturn();
    }

    private InventoryDtos.StockMovementRequest movement(Long productId, Long warehouseId,
                                                        String quantity, String sourceRef, String reason,
                                                        Long lotId, String lotNumber, LocalDate expiryDate) {
        return new InventoryDtos.StockMovementRequest(productId, warehouseId, new BigDecimal(quantity),
                sourceRef, reason, null, null, lotId, lotNumber, expiryDate);
    }

    @Test
    void lotTrackedReceiptsUseFefoAndQuarantineBlocksOutbound() throws Exception {
        Env env = setup("lot");
        Long product = createProduct(env.admin(), "M4-LOT-1", env.category(), env.unit(),
                Product.TrackingPolicy.EXPIRY, null);
        LocalDate soon = LocalDate.now(ZoneOffset.UTC).plusDays(10);
        LocalDate later = LocalDate.now(ZoneOffset.UTC).plusDays(60);

        MvcResult soonReceipt = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "5", "LOT-PO-1", "Soon lot", null, "SOON", soon));
        assertEquals(201, soonReceipt.getResponse().getStatus());
        Long soonLotId = tree(soonReceipt).get("lotId").asLong();
        assertEquals("SOON", tree(soonReceipt).get("lotNumber").asText());

        MvcResult laterReceipt = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "10", "LOT-PO-2", "Later lot", null, "LATER", later));
        assertEquals(201, laterReceipt.getResponse().getStatus());
        Long laterLotId = tree(laterReceipt).get("lotId").asLong();

        MvcResult soonBalance = mvc.perform(get("/api/v1/inventory/balances")
                        .param("lotId", soonLotId.toString())
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, tree(soonBalance).get("items").size());
        assertEquals("SOON", tree(soonBalance).get("items").get(0).get("lotNumber").asText());
        assertEquals(soon.toString(), tree(soonBalance).get("items").get(0).get("expiryDate").asText());

        MvcResult balances = mvc.perform(get("/api/v1/inventory/balances")
                        .param("productId", product.toString())
                        .param("warehouseId", env.whMain().toString())
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(2, tree(balances).get("items").size());

        MvcResult issue = postJson("/api/v1/inventory/issues", env.officer(),
                movement(product, env.whMain(), "7", "LOT-ISS-1", "FEFO issue", null, null, null));
        assertEquals(201, issue.getResponse().getStatus());
        assertEquals(-5, tree(issue).get("quantityDelta").decimalValue().intValue());
        assertEquals(soonLotId, tree(issue).get("lotId").asLong());

        MvcResult secondLeg = mvc.perform(get("/api/v1/inventory/movements")
                        .param("productId", product.toString())
                        .param("movementType", "ISSUE")
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(2, tree(secondLeg).get("totalElements").asInt());
        assertEquals(-2, tree(secondLeg).get("items").get(0).get("quantityDelta").decimalValue().intValue());
        assertEquals(laterLotId, tree(secondLeg).get("items").get(0).get("lotId").asLong());

        assertEquals(200, postJson("/api/v1/inventory/lots/" + laterLotId + "/quarantine",
                env.manager(), null).getResponse().getStatus());

        MvcResult blocked = postJson("/api/v1/inventory/issues", env.officer(),
                movement(product, env.whMain(), "1", "LOT-ISS-2", "Quarantined lot", null, null, null));
        assertEquals(409, blocked.getResponse().getStatus());
        assertEquals("INSUFFICIENT_STOCK", tree(blocked).get("code").asText());

        assertEquals(200, postJson("/api/v1/inventory/lots/" + laterLotId + "/activate",
                env.manager(), null).getResponse().getStatus());
        MvcResult released = postJson("/api/v1/inventory/issues", env.officer(),
                movement(product, env.whMain(), "1", "LOT-ISS-3", "Released lot", null, null, null));
        assertEquals(201, released.getResponse().getStatus());
        assertEquals(laterLotId, tree(released).get("lotId").asLong());

        mvc.perform(get("/api/v1/inventory/reconciliation")
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discrepancyCount").value(0));
    }

    @Test
    void openingBalancesUomConversionsAndMst004DeactivationGuardAreEnforced() throws Exception {
        Env env = setup("uom");
        Long pack = createUnit(env.admin(), "M4PACK-" + env.locationA(), "count", new BigDecimal("12"));
        Long product = createProduct(env.admin(), "M4-UOM-1", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, null);

        MvcResult conversion = postJson("/api/v1/products/" + product + "/uom-conversions", env.admin(),
                new InventoryUomService.UomConversionRequest(pack, env.unit(), new BigDecimal("12"), null));
        assertEquals(201, conversion.getResponse().getStatus());
        long conversionId = tree(conversion).get("id").asLong();
        mvc.perform(get("/api/v1/products/" + product + "/uom-conversions")
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        MvcResult opening = postJson("/api/v1/inventory/opening-balances", env.manager(),
                new InventoryDtos.OpeningBalanceRequest(product, env.whMain(), new BigDecimal("2"),
                        "OPEN-INV-1", "Controlled opening balance", null, pack,
                        null, null, null));
        assertEquals(201, opening.getResponse().getStatus());
        assertEquals("OPENING_BALANCE", tree(opening).get("movementType").asText());
        assertEquals(24, tree(opening).get("quantityDelta").decimalValue().intValue());
        assertEquals(pack.intValue(), tree(opening).get("sourceUomId").asInt());
        assertEquals(2, tree(opening).get("sourceQuantity").decimalValue().intValue());

        MvcResult deactivate = postJson("/api/v1/products/" + product + "/deactivate", env.admin(), null);
        assertEquals(409, deactivate.getResponse().getStatus());
        assertEquals("CONFLICT", tree(deactivate).get("code").asText());

        Long unusedProduct = createProduct(env.admin(), "M4-UOM-2", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, null);
        assertEquals(200, postJson("/api/v1/products/" + unusedProduct + "/deactivate",
                env.admin(), null).getResponse().getStatus());
        MvcResult blockedReceipt = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(unusedProduct, env.whMain(), "1", "PO-BLOCK", "Inactive product",
                        null, null, null));
        assertEquals(409, blockedReceipt.getResponse().getStatus());

        Long weightUnit = createUnit(env.admin(), "M4KG-" + env.locationA(), "weight", BigDecimal.ONE);
        MvcResult mismatch = postJson("/api/v1/products/" + product + "/uom-conversions", env.admin(),
                new InventoryUomService.UomConversionRequest(weightUnit, env.unit(), BigDecimal.ONE, null));
        assertEquals(409, mismatch.getResponse().getStatus());

        assertEquals(200, postJson("/api/v1/products/" + product + "/uom-conversions/" + conversionId
                + "/deactivate", env.admin(), null).getResponse().getStatus());
    }

    @Test
    void transferApprovalWorkflowEnforcesSeparationOfDutiesAndRecordsEvents() throws Exception {
        Env env = setup("trf");
        Long product = createProduct(env.admin(), "M4-TRF-1", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, null);
        assertEquals(201, postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "20", "TRF-PO", "Receipt", null, null, null))
                .getResponse().getStatus());

        InventoryDtos.TransferRequest request = new InventoryDtos.TransferRequest(
                env.whMain(), env.whDist(),
                List.of(new InventoryDtos.TransferLineRequest(product, new BigDecimal("6"))),
                "TRF-REQ-1", "Replenish");
        MvcResult created = postJson("/api/v1/inventory/transfers/requests", env.officer(), request);
        assertEquals(201, created.getResponse().getStatus());
        long transferId = tree(created).get("id").asLong();
        assertEquals("DRAFT", tree(created).get("status").asText());

        assertEquals(200, postJson("/api/v1/inventory/transfers/" + transferId + "/submit",
                env.officer(), null).getResponse().getStatus());
        assertEquals(403, postJson("/api/v1/inventory/transfers/" + transferId + "/approve",
                env.officer(), null).getResponse().getStatus());

        MvcResult approved = postJson("/api/v1/inventory/transfers/" + transferId + "/approve",
                env.manager(), new InventoryDtos.ApprovalDecisionRequest("Verified count"));
        assertEquals(200, approved.getResponse().getStatus());
        assertEquals("POSTED", tree(approved).get("status").asText());
        assertEquals(14, jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances WHERE product_id = ? AND warehouse_id = ?",
                BigDecimal.class, product, env.whMain()).intValue());
        assertEquals(6, jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances WHERE product_id = ? AND warehouse_id = ?",
                BigDecimal.class, product, env.whDist()).intValue());

        MvcResult rejectedRequest = postJson("/api/v1/inventory/transfers/requests", env.officer(), request);
        long rejectId = tree(rejectedRequest).get("id").asLong();
        postJson("/api/v1/inventory/transfers/" + rejectId + "/submit", env.officer(), null);
        MvcResult rejected = postJson("/api/v1/inventory/transfers/" + rejectId + "/reject",
                env.manager(), new InventoryDtos.ApprovalDecisionRequest("Wrong destination"));
        assertEquals(200, rejected.getResponse().getStatus());
        assertEquals("REJECTED", tree(rejected).get("status").asText());

        MvcResult events = mvc.perform(get("/api/v1/inventory/approval-events")
                        .param("entityType", "STOCK_TRANSFER")
                        .param("entityId", String.valueOf(transferId))
                        .header("Authorization", "Bearer " + env.admin()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(3, tree(events).get("items").size());
        assertEquals("APPROVED", tree(events).get("items").get(0).get("action").asText());
    }

    @Test
    void stockCountApprovalAndRejectionWorkflowsProtectTheLedger() throws Exception {
        Env env = setup("cnt");
        Long product = createProduct(env.admin(), "M4-CNT-1", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, null);
        postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "10", "CNT-PO", "Receipt", null, null, null));

        InventoryDtos.CreateCountRequest countRequest = new InventoryDtos.CreateCountRequest(
                env.whMain(), null, "CNT-REF-1", "Cycle count",
                List.of(new InventoryDtos.CountLineRequest(product, new BigDecimal("12"))));
        MvcResult created = postJson("/api/v1/inventory/counts", env.officer(), countRequest);
        assertEquals(201, created.getResponse().getStatus());
        long countId = tree(created).get("id").asLong();

        MvcResult tooEarly = postJson("/api/v1/inventory/counts/" + countId + "/post",
                env.manager(), null);
        assertEquals(409, tooEarly.getResponse().getStatus());

        assertEquals(200, postJson("/api/v1/inventory/counts/" + countId + "/submit",
                env.officer(), null).getResponse().getStatus());
        MvcResult rejected = postJson("/api/v1/inventory/counts/" + countId + "/reject",
                env.manager(), new InventoryDtos.ApprovalDecisionRequest("Recount required"));
        assertEquals(200, rejected.getResponse().getStatus());
        assertEquals("REJECTED", tree(rejected).get("status").asText());
        assertEquals(10, jdbc.queryForObject("SELECT quantity_on_hand FROM stock_balances",
                BigDecimal.class).intValue());

        MvcResult second = postJson("/api/v1/inventory/counts", env.officer(), countRequest);
        long secondId = tree(second).get("id").asLong();
        postJson("/api/v1/inventory/counts/" + secondId + "/submit", env.officer(), null);
        MvcResult posted = postJson("/api/v1/inventory/counts/" + secondId + "/post",
                env.manager(), new InventoryDtos.ApprovalDecisionRequest("Approved"));
        assertEquals(200, posted.getResponse().getStatus());
        assertEquals("POSTED", tree(posted).get("status").asText());
        assertEquals(12, jdbc.queryForObject("SELECT quantity_on_hand FROM stock_balances",
                BigDecimal.class).intValue());
    }

    @Test
    void thresholdCrudAndLowStockReportIncludeZeroBalanceProducts() throws Exception {
        Env env = setup("thr");
        Long product = createProduct(env.admin(), "M4-THR-1", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, new BigDecimal("5"));

        MvcResult lowStock = mvc.perform(get("/api/v1/reports/inventory/low-stock")
                        .param("warehouseId", env.whMain().toString())
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, tree(lowStock).size());
        assertEquals(0, tree(lowStock).get(0).get("quantityOnHand").decimalValue().intValue());
        assertEquals(5, tree(lowStock).get(0).get("lowStockThreshold").decimalValue().intValue());

        MvcResult set = mvc.perform(put("/api/v1/warehouses/" + env.whMain() + "/products/" + product
                        + "/low-stock-threshold")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json")
                        .content(json(new InventoryDtos.ThresholdRequest(new BigDecimal("10")))))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(10, tree(set).get("lowStockThreshold").decimalValue().intValue());

        MvcResult get = mvc.perform(get("/api/v1/warehouses/" + env.whMain() + "/products/" + product
                        + "/low-stock-threshold")
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(10, tree(get).get("lowStockThreshold").decimalValue().intValue());

        assertEquals(200, mvc.perform(delete("/api/v1/warehouses/" + env.whMain() + "/products/" + product
                        + "/low-stock-threshold")
                        .header("Authorization", "Bearer " + env.admin()))
                .andReturn().getResponse().getStatus());
        MvcResult afterDelete = mvc.perform(get("/api/v1/warehouses/" + env.whMain() + "/products/" + product
                        + "/low-stock-threshold")
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(5, tree(afterDelete).get("lowStockThreshold").decimalValue().intValue());

        postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "6", "THR-PO", "Receipt", null, null, null));
        MvcResult notLow = mvc.perform(get("/api/v1/reports/inventory/low-stock")
                        .param("warehouseId", env.whMain().toString())
                        .header("Authorization", "Bearer " + env.officer()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(0, tree(notLow).size());
    }

    @Test
    void sourceReferenceAndLotValidationRulesAreEnforced() throws Exception {
        Env env = setup("val");
        Long product = createProduct(env.admin(), "M4-VAL-1", env.category(), env.unit(),
                Product.TrackingPolicy.NONE, null);
        Long tracked = createProduct(env.admin(), "M4-VAL-2", env.category(), env.unit(),
                Product.TrackingPolicy.LOT, null);

        MvcResult missingReference = postJson("/api/v1/inventory/receipts", env.officer(),
                new InventoryDtos.StockMovementRequest(product, env.whMain(), BigDecimal.ONE,
                        "", "Missing source", null, null, null, null, null));
        assertEquals(400, missingReference.getResponse().getStatus());
        assertEquals("VALIDATION_FAILED", tree(missingReference).get("code").asText());

        MvcResult unexpectedLot = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(product, env.whMain(), "1", "VAL-PO-1", "Untracked", null, "L1", null));
        assertEquals(400, unexpectedLot.getResponse().getStatus());

        MvcResult missingLot = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(tracked, env.whMain(), "1", "VAL-PO-2", "Tracked", null, null, null));
        assertEquals(400, missingLot.getResponse().getStatus());

        MvcResult expired = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(tracked, env.whMain(), "1", "VAL-PO-3", "Expired",
                        null, "EXP", LocalDate.now(ZoneOffset.UTC).minusDays(1)));
        assertEquals(409, expired.getResponse().getStatus());

        MvcResult accepted = postJson("/api/v1/inventory/receipts", env.officer(),
                movement(tracked, env.whMain(), "3", "VAL-PO-4", "Valid lot",
                        null, "OK", LocalDate.now(ZoneOffset.UTC).plusDays(30)));
        assertEquals(201, accepted.getResponse().getStatus());
    }
}
