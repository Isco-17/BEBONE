package com.bebone;

import com.bebone.inventory.InventoryDtos;
import com.bebone.locations.LocationDtos;
import com.bebone.locations.WarehouseAccess;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InventoryAuthorizationIntegrationTest extends IntegrationTestBase {

    @Test
    void rolePermissionsEnforceSeparationOfDuties() throws Exception {
        String adminToken = createAdminAndLogin("authadmin");
        Long loc = createLocation(adminToken, "LIRA-AUTH");
        Long wh = createWarehouse(adminToken, loc, "AUTH-WH", "Auth Warehouse");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "AUTH-SKU", cat, uom);

        createUser("authsales", "SalesPass123!", "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        createUser("authauditor", "AuditPass123!", "AUDITOR", UserRole.ScopeType.GLOBAL, null);
        createUser("authofficer", "OfficerPass123!", "INVENTORY_OFFICER", UserRole.ScopeType.GLOBAL, null);
        createUser("authmanager", "ManagerPass123!", "GENERAL_MANAGER", UserRole.ScopeType.GLOBAL, null);
        String sales = login("authsales", "SalesPass123!");
        String auditor = login("authauditor", "AuditPass123!");
        String officer = login("authofficer", "OfficerPass123!");
        String manager = login("authmanager", "ManagerPass123!");

        var receipt = new InventoryDtos.StockMovementRequest(product, wh, new BigDecimal("10"),
                "AUTH-PO", "Opening", null);
        var adjustment = new InventoryDtos.AdjustmentRequest(product, wh, new BigDecimal("1"),
                "AUTH-ADJ", "Correction");

        mvc.perform(get("/api/v1/inventory/balances").header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + sales)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + auditor)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + manager)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/adjustments").header("Authorization", "Bearer " + officer)
                        .contentType("application/json").content(json(adjustment)))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + officer)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/inventory/adjustments").header("Authorization", "Bearer " + manager)
                        .contentType("application/json").content(json(adjustment)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/inventory/movements").header("Authorization", "Bearer " + auditor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/v1/reports/inventory/low-stock").header("Authorization", "Bearer " + auditor))
                .andExpect(status().isOk());
    }

    @Test
    void explicitWarehouseAssignmentsNarrowLocationScopeAndEnforceAccessLevel() throws Exception {
        String adminToken = createAdminAndLogin("scopeadmin");
        Long loc = createLocation(adminToken, "SCOPE-LOC");
        Long whA = createWarehouse(adminToken, loc, "SCOPE-A", "Warehouse A");
        Long whB = createWarehouse(adminToken, loc, "SCOPE-B", "Warehouse B");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "SCOPE-SKU", cat, uom);
        String userId = createUser("scopeofficer", "ScopePass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, loc);
        String officer = login("scopeofficer", "ScopePass123!");
        String viewUserId = createUser("scopeviewer", "ViewerPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, loc);
        String viewer = login("scopeviewer", "ViewerPass123!");

        mvc.perform(post("/api/v1/warehouses/" + whA + "/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(
                                Long.valueOf(userId), WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/warehouses/" + whA + "/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(
                                Long.valueOf(viewUserId), WarehouseAccess.AccessLevel.VIEW))))
                .andExpect(status().isCreated());

        var receipt = new InventoryDtos.StockMovementRequest(product, whA, new BigDecimal("10"),
                "SCOPE-PO", "Opening", null);
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + viewer)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + officer)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isCreated());

        var unassignedReceipt = new InventoryDtos.StockMovementRequest(product, whB, new BigDecimal("10"),
                "SCOPE-PO-B", "Opening", null);
        mvc.perform(post("/api/v1/inventory/receipts").header("Authorization", "Bearer " + officer)
                        .contentType("application/json").content(json(unassignedReceipt)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/inventory/balances").param("warehouseId", String.valueOf(whB))
                        .header("Authorization", "Bearer " + officer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/inventory/balances").header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/reports/inventory/low-stock").header("Authorization", "Bearer " + officer))
                .andExpect(status().isOk());

        mvc.perform(delete("/api/v1/warehouses/" + whA + "/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/inventory/issues").header("Authorization", "Bearer " + officer)
                        .contentType("application/json").content(json(receipt)))
                .andExpect(status().isForbidden());
    }

    @Test
    void transferRequiresAccessToBothWarehouses() throws Exception {
        String adminToken = createAdminAndLogin("xferadmin");
        Long locA = createLocation(adminToken, "LOC-A");
        Long locB = createLocation(adminToken, "LOC-B");
        Long whA = createWarehouse(adminToken, locA, "XFER-A", "A");
        Long whB = createWarehouse(adminToken, locB, "XFER-B", "B");
        Long cat = createCategory(adminToken, "WINE");
        Long uom = createUnit(adminToken, "BOTTLE");
        Long product = createProduct(adminToken, "XFER-SKU", cat, uom);
        String officerId = createUser("xferofficer", "XferPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, locA);
        String officer = login("xferofficer", "XferPass123!");

        mvc.perform(post("/api/v1/inventory/receipts")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new InventoryDtos.StockMovementRequest(product, whA,
                                new BigDecimal("10"), "XFER-PO", "Opening", null))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/warehouses/" + whB + "/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(
                                Long.valueOf(officerId), WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/inventory/transfers")
                        .header("Authorization", "Bearer " + officer)
                        .contentType("application/json")
                        .content(json(new InventoryDtos.TransferRequest(whA, whB,
                                List.of(new InventoryDtos.TransferLineRequest(product, new BigDecimal("5"))),
                                "XFER-1", "Authorised transfer"))))
                .andExpect(status().isForbidden());
    }
}
