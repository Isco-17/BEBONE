package com.bebone;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProcurementConcurrencyIntegrationTest extends IntegrationTestBase {

    private record Env(String admin, String procurement, String store, Long warehouseId,
                       Long categoryId, Long uomId, Long productId, Long supplierId) {}

    private Env setup() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String prefix = suffix.substring(0, 4).toUpperCase();
        String admin = createAdminAndLogin("cadmin-" + suffix);
        Long loc = createLocation(admin, "CL-" + prefix);
        Long wh = createWarehouse(admin, loc, "CW-" + prefix, "Concurrent WH");
        Long cat = createCategory(admin, "CC-" + prefix);
        Long uom = createUnit(admin, "CU-" + prefix);
        Long product = createProduct(admin, "CSKU-" + prefix, cat, uom);

        createUser("cproc-" + suffix, "ProcPass123!", "PROCUREMENT_OFFICER",
                com.bebone.users.UserRole.ScopeType.GLOBAL, null);
        createUser("cstore-" + suffix, "StorePass123!", "INVENTORY_OFFICER",
                com.bebone.users.UserRole.ScopeType.LOCATION, loc);
        Long storeUserId = users.findByUsernameIgnoreCase("cstore-" + suffix).orElseThrow().getId();
        mvc.perform(post("/api/v1/warehouses/" + wh + "/users")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.AssignWarehouseAccessRequest(
                                storeUserId, com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        String procurement = login("cproc-" + suffix, "ProcPass123!");
        String store = login("cstore-" + suffix, "StorePass123!");
        MvcResult supplierRes = mvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + procurement)
                        .contentType("application/json")
                        .content(json(Map.of("supplierCode", "CSUP-" + prefix, "businessName", "Concurrent Supplies"))))
                .andExpect(status().isCreated()).andReturn();
        return new Env(admin, procurement, store, wh, cat, uom, product,
                tree(supplierRes).get("id").asLong());
    }

    private JsonNode createIssuedPo(Env env, BigDecimal qty) throws Exception {
        MvcResult poRes = mvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + env.procurement())
                        .contentType("application/json")
                        .content(json(Map.of("supplierId", env.supplierId(),
                                "orderDate", "2026-12-29", "expectedDeliveryDate", "2027-01-15",
                                "currencyCode", "UGX",
                                "lines", List.of(Map.of("productId", env.productId(),
                                        "orderedQuantity", qty.toPlainString(), "unitPrice", 1000,
                                        "baseUomId", env.uomId()))))))
                .andExpect(status().isCreated()).andReturn();
        long poId = tree(poRes).get("id").asLong();
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/submit")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/approve")
                        .header("Authorization", "Bearer " + env.admin())
                        .contentType("application/json").content(json(Map.of("comment", "Approved"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/purchase-orders/" + poId + "/issue")
                        .header("Authorization", "Bearer " + env.procurement()))
                .andExpect(status().isOk());
        return tree(poRes);
    }

    private long createDraftGrn(Env env, long poId, long poLineId, BigDecimal accepted) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/goods-receipts")
                        .header("Authorization", "Bearer " + env.store())
                        .contentType("application/json")
                        .content(json(Map.of("purchaseOrderId", poId, "warehouseId", env.warehouseId(),
                                "lines", List.of(Map.of("purchaseOrderLineId", poLineId,
                                        "deliveredQuantity", accepted.toPlainString(),
                                        "acceptedQuantity", accepted.toPlainString(),
                                        "rejectedQuantity", 0))))))
                .andExpect(status().isCreated()).andReturn();
        return tree(res).get("id").asLong();
    }

    @Test
    void concurrentGrnPostsCannotOverReceiveAgainstSamePoLine() throws Exception {
        Env env = setup();
        JsonNode po = createIssuedPo(env, new BigDecimal("10"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();
        long grnA = createDraftGrn(env, poId, poLineId, new BigDecimal("10"));
        long grnB = createDraftGrn(env, poId, poLineId, new BigDecimal("10"));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> f1 = pool.submit(() -> postGrn(env, grnA, "C-A-" + grnA, start));
            Future<Integer> f2 = pool.submit(() -> postGrn(env, grnB, "C-B-" + grnB, start));
            start.countDown();
            int s1 = f1.get(60, TimeUnit.SECONDS);
            int s2 = f2.get(60, TimeUnit.SECONDS);
            assertTrue((s1 == 200 && s2 == 409) || (s1 == 409 && s2 == 200), "s1=" + s1 + ", s2=" + s2);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(0, new BigDecimal("10").compareTo(jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances WHERE product_id = ? AND warehouse_id = ?",
                BigDecimal.class, env.productId(), env.warehouseId())));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM goods_receipts WHERE purchase_order_id = ? AND status = 'POSTED'",
                Integer.class, poId));
    }

    @Test
    void concurrentPostsWithSameIdempotencyKeyPostOnlyOnce() throws Exception {
        Env env = setup();
        JsonNode po = createIssuedPo(env, new BigDecimal("5"));
        long poId = po.get("id").asLong();
        long poLineId = po.get("lines").get(0).get("id").asLong();
        long grnId = createDraftGrn(env, poId, poLineId, new BigDecimal("5"));
        String key = "C-SAME-" + grnId;

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> f1 = pool.submit(() -> postGrn(env, grnId, key, start));
            Future<Integer> f2 = pool.submit(() -> postGrn(env, grnId, key, start));
            start.countDown();
            int s1 = f1.get(60, TimeUnit.SECONDS);
            int s2 = f2.get(60, TimeUnit.SECONDS);
            assertTrue((s1 == 200 && s2 == 409) || (s1 == 409 && s2 == 200), "s1=" + s1 + ", s2=" + s2);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, new BigDecimal("5").compareTo(jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances WHERE product_id = ? AND warehouse_id = ?",
                BigDecimal.class, env.productId(), env.warehouseId())));
    }

    private int postGrn(Env env, long grnId, String key, CountDownLatch start) {
        try {
            start.await();
            return mvc.perform(post("/api/v1/goods-receipts/" + grnId + "/post")
                            .header("Authorization", "Bearer " + env.store())
                            .header("Idempotency-Key", key))
                    .andReturn().getResponse().getStatus();
        } catch (Exception ex) {
            return 500;
        }
    }
}
