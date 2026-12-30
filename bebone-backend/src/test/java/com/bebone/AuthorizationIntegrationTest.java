package com.bebone;

import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthorizationIntegrationTest extends IntegrationTestBase {

    @Test
    void permittedRoleCanMaintainCatalogueWhileReadOnlyRolesAreDenied() throws Exception {
        String adminToken = createAdminAndLogin("rbacadmin");
        String adminId = users.findByUsernameIgnoreCase("rbacadmin").orElseThrow().getId().toString();
        createUser("rbacauditor", "AuditorPass123!", "AUDITOR", UserRole.ScopeType.GLOBAL, null);
        createUser("rbacsales", "SalesUserPass123!", "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        String auditorToken = login("rbacauditor", "AuditorPass123!");
        String salesToken = login("rbacsales", "SalesUserPass123!");

        Long categoryId = createCategory(adminToken, "WINE");
        Long unitId = createUnit(adminToken, "CASE");
        org.junit.jupiter.api.Assertions.assertNotNull(categoryId);
        org.junit.jupiter.api.Assertions.assertNotNull(unitId);

        mvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + auditorToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.CategoryDtos.CreateCategoryRequest("BAD", "Bad", null))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.ProductRequest("BAD-1", "Bad", null, categoryId, unitId))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/products").header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/audit-events").header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/audit-events").header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users/" + adminId).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("rbacadmin"));
    }

    @Test
    void locationScopedRoleCannotAccessOtherLocationsOrWarehouses() throws Exception {
        String adminToken = createAdminAndLogin("scopeadmin");
        Long locA = createLocation(adminToken, "LIRA");
        Long locB = createLocation(adminToken, "KAMPALA");

        MvcResult warehouseA = mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateWarehouseRequest(
                                locA, "WH-LIRA", "Lira Main Warehouse"))))
                .andExpect(status().isCreated())
                .andReturn();
        MvcResult warehouseB = mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateWarehouseRequest(
                                locB, "WH-KLA", "Kampala Depot"))))
                .andExpect(status().isCreated())
                .andReturn();
        long whA = tree(warehouseA).get("id").asLong();
        long whB = tree(warehouseB).get("id").asLong();

        createUser("warehousea", "WarehousePass123!", "INVENTORY_OFFICER",
                UserRole.ScopeType.LOCATION, locA);
        String scopedToken = login("warehousea", "WarehousePass123!");

        mvc.perform(get("/api/v1/locations/" + locA).header("Authorization", "Bearer " + scopedToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/locations/" + locB).header("Authorization", "Bearer " + scopedToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/warehouses/" + whA).header("Authorization", "Bearer " + scopedToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/warehouses/" + whB).header("Authorization", "Bearer " + scopedToken))
                .andExpect(status().isForbidden());

        MvcResult listResult = mvc.perform(get("/api/v1/locations")
                        .header("Authorization", "Bearer " + scopedToken))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals(1, tree(listResult).get("totalElements").asInt());
        org.junit.jupiter.api.Assertions.assertEquals("LIRA", tree(listResult).get("items").get(0).get("code").asText());

        mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + scopedToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateWarehouseRequest(
                                locB, "WH-NEW", "Unauthorised Depot"))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/locations")
                        .header("Authorization", "Bearer " + scopedToken)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateLocationRequest(
                                "NEW", "New", "BRANCH", null))))
                .andExpect(status().isForbidden());
    }

    @Test
    void lastGlobalAdministratorCannotBeDeactivated() throws Exception {
        String adminToken = createAdminAndLogin("soloadmin");
        String adminId = users.findByUsernameIgnoreCase("soloadmin").orElseThrow().getId().toString();

        mvc.perform(post("/api/v1/users/" + adminId + "/deactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        String secondId = createUser("secondadmin", "SecondPass123!",
                "SYSTEM_ADMINISTRATOR", UserRole.ScopeType.GLOBAL, null);
        String secondToken = login("secondadmin", "SecondPass123!");
        mvc.perform(post("/api/v1/users/" + adminId + "/deactivate")
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/users/" + secondId + "/deactivate")
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isConflict());
    }

    private String createAdminAndLogin(String username) throws Exception {
        createAdmin(username);
        return login(username, "AdminPass1234!");
    }
}
