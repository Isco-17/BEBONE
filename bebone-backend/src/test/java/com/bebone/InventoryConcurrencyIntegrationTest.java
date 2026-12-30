package com.bebone;

import com.bebone.inventory.InventoryDtos;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InventoryConcurrencyIntegrationTest extends IntegrationTestBase {

    @Test
    void simultaneousIssuesCannotProduceNegativeStock() throws Exception {
        String adminToken = createAdminAndLogin("concadmin");
        Long loc = createLocation(adminToken, "CONC-LOC");
        Long wh = createWarehouse(adminToken, loc, "CONC-WH", "Concurrent Warehouse");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "CONC-SKU", cat, uom);
        createUser("concofficer", "ConcPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, loc);
        String officer = login("concofficer", "ConcPass123!");

        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + officer)
                        .contentType("application/json")
                        .content(json(new InventoryDtos.StockMovementRequest(product, wh,
                                new BigDecimal("100"), "CONC-PO", "Opening", null))))
                .andExpect(status().isCreated());

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                start.await();
                return mvc.perform(post("/api/v1/inventory/issues")
                                .header("Authorization", "Bearer " + officer)
                                .contentType("application/json")
                                .content(json(new InventoryDtos.StockMovementRequest(product, wh,
                                        new BigDecimal("15"), "CONC-ISS-" + index, "Concurrent issue", null))))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        int created = 0;
        int conflict = 0;
        for (Future<Integer> future : futures) {
            int status = future.get(60, TimeUnit.SECONDS);
            if (status == 201) created++;
            else if (status == 409) conflict++;
            else fail("Unexpected status " + status);
        }
        pool.shutdownNow();

        assertEquals(6, created);
        assertEquals(4, conflict);
        BigDecimal expected = new BigDecimal("10");
        assertEquals(0, expected.compareTo(jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances WHERE product_id = ? AND warehouse_id = ?",
                BigDecimal.class, product, wh)));
        assertEquals(0, expected.compareTo(jdbc.queryForObject(
                "SELECT SUM(quantity_delta) FROM stock_movements WHERE status = 'POSTED'",
                BigDecimal.class)));
        mvc.perform(get("/api/v1/inventory/reconciliation").header("Authorization", "Bearer " + officer))
                .andExpect(jsonPath("$.discrepancyCount").value(0));
    }

    @Test
    void concurrentDuplicateRequestsWithSameIdempotencyKeyPostOnce() throws Exception {
        String adminToken = createAdminAndLogin("idemadmin");
        Long loc = createLocation(adminToken, "IDEM-LOC");
        Long wh = createWarehouse(adminToken, loc, "IDEM-WH", "Idempotent Warehouse");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "IDEM-SKU", cat, uom);
        createUser("idemofficer", "IdemPass123!", "INVENTORY_OFFICER", UserRole.ScopeType.LOCATION, loc);
        String officer = login("idemofficer", "IdemPass123!");

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return mvc.perform(post("/api/v1/inventory/receipts")
                                .header("Authorization", "Bearer " + officer)
                                .header("Idempotency-Key", "same-key-across-threads")
                                .contentType("application/json")
                                .content(json(new InventoryDtos.StockMovementRequest(product, wh,
                                        new BigDecimal("25"), "IDEM-PO", "Opening", null))))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        int created = 0;
        int conflict = 0;
        for (Future<Integer> future : futures) {
            int status = future.get(60, TimeUnit.SECONDS);
            if (status == 201) created++;
            else if (status == 409) conflict++;
            else fail("Unexpected status " + status);
        }
        pool.shutdownNow();

        assertEquals(1, created);
        assertEquals(3, conflict);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class));
        assertEquals(0, new BigDecimal("25").compareTo(jdbc.queryForObject(
                "SELECT quantity_on_hand FROM stock_balances", BigDecimal.class)));
    }
}
