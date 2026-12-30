package com.bebone;

import com.bebone.locations.LocationDtos;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WarehouseMasterDataIntegrationTest extends IntegrationTestBase {

    @Test
    void warehouseCrudEnforcesUniqueCodeAndStatusTransitions() throws Exception {
        String adminToken = createAdminAndLogin("whadmin");
        Long locationId = createLocation(adminToken, "LIRA");

        MvcResult created = mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.CreateWarehouseRequest(locationId, "main", "Main Warehouse",
                                "Primary depot", "Plot 1, Lira"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MAIN"))
                .andExpect(jsonPath("$.description").value("Primary depot"))
                .andExpect(jsonPath("$.address").value("Plot 1, Lira"))
                .andReturn();
        long warehouseId = tree(created).get("id").asLong();

        mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.CreateWarehouseRequest(locationId, "MAIN", "Duplicate"))))
                .andExpect(status().isConflict());

        mvc.perform(put("/api/v1/warehouses/" + warehouseId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.UpdateWarehouseRequest("Main Depot", "Updated", "Lira"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Main Depot"));

        mvc.perform(patch("/api/v1/warehouses/" + warehouseId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.WarehouseStatusRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(patch("/api/v1/warehouses/" + warehouseId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.WarehouseStatusRequest(true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void storageLocationsBelongToParentWarehouseAndHaveUniqueCodesPerWarehouse() throws Exception {
        String adminToken = createAdminAndLogin("locadmin");
        Long locationId = createLocation(adminToken, "CENTRAL");
        Long whA = createWarehouse(adminToken, locationId, "WH-A", "Warehouse A");
        Long whB = createWarehouse(adminToken, locationId, "WH-B", "Warehouse B");

        MvcResult created = mvc.perform(post("/api/v1/warehouses/" + whA + "/locations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.CreateStorageLocationRequest("bin-1", "Bin 1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("BIN-1"))
                .andExpect(jsonPath("$.warehouseId").value(whA))
                .andReturn();
        long locationDbId = tree(created).get("id").asLong();

        mvc.perform(post("/api/v1/warehouses/" + whA + "/locations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.CreateStorageLocationRequest("BIN-1", "Duplicate"))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/warehouses/" + whB + "/locations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.CreateStorageLocationRequest("BIN-1", "Bin 1 in B"))))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/warehouses/" + whA + "/locations")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mvc.perform(patch("/api/v1/warehouses/" + whB + "/locations/" + locationDbId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.WarehouseStatusRequest(false))))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/v1/warehouses/" + whA + "/locations/" + locationDbId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.WarehouseStatusRequest(false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void warehouseAccessAssignmentCanBeGrantedUpdatedAndRevoked() throws Exception {
        String adminToken = createAdminAndLogin("accessadmin");
        Long locationId = createLocation(adminToken, "ACCESS-LOC");
        Long whId = createWarehouse(adminToken, locationId, "ACC-WH", "Access Warehouse");
        String userId = createUser("whclerk", "ClerkPass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.GLOBAL, null);

        MvcResult assigned = mvc.perform(post("/api/v1/warehouses/" + whId + "/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(
                                Long.valueOf(userId), com.bebone.locations.WarehouseAccess.AccessLevel.VIEW))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessLevel").value("VIEW"))
                .andReturn();
        long assignmentId = tree(assigned).get("id").asLong();

        mvc.perform(get("/api/v1/warehouses/" + whId + "/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("whclerk"));

        mvc.perform(post("/api/v1/warehouses/" + whId + "/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new LocationDtos.AssignWarehouseAccessRequest(
                                Long.valueOf(userId), com.bebone.locations.WarehouseAccess.AccessLevel.OPERATE))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessLevel").value("OPERATE"));

        mvc.perform(delete("/api/v1/warehouses/" + whId + "/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_warehouse_access WHERE id = ? AND active = false",
                Integer.class, assignmentId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action = 'WAREHOUSE_ACCESS_GRANTED'",
                Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action = 'WAREHOUSE_ACCESS_REVOKED'",
                Integer.class));
    }
}
