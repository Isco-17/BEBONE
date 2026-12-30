package com.bebone;

import com.bebone.catalog.ProductService;
import com.bebone.common.ConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CatalogueAndAuditIntegrationTest extends IntegrationTestBase {
    @Autowired private ProductService productService;

    @Test
    void productCrudValidationPaginationAndAuditEvents() throws Exception {
        String token = createAdminAndLogin("catalogadmin");
        Long categoryId = createCategory(token, "WINES");
        Long unitId = createUnit(token, "BOTTLE");
        Long productId = createProduct(token, "BEB-RED-001", categoryId, unitId);

        mvc.perform(get("/api/v1/products/" + productId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("BEB-RED-001"))
                .andExpect(jsonPath("$.active").value(true));

        MvcResult search = mvc.perform(get("/api/v1/products")
                        .param("q", "red")
                        .param("categoryId", categoryId.toString())
                        .param("active", "true")
                        .param("size", "5")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals(1, tree(search).get("totalElements").asInt());
        org.junit.jupiter.api.Assertions.assertEquals("BEB-RED-001", tree(search).get("items").get(0).get("sku").asText());

        mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.ProductRequest("beb-red-001", "Duplicate",
                                null, categoryId, unitId))))
                .andExpect(status().isConflict());

        MvcResult invalid = mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.ProductRequest(" ", " ", null, null, null))))
                .andExpect(status().isBadRequest())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals("VALIDATION_FAILED", tree(invalid).get("code").asText());
        org.junit.jupiter.api.Assertions.assertTrue(tree(invalid).get("fields").has("sku"));

        mvc.perform(put("/api/v1/products/" + productId)
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.ProductRequest("BEB-RED-001", "Updated Red Wine",
                                "Synthetic", categoryId, unitId,
                                com.bebone.catalog.Product.TrackingPolicy.BATCH,
                                java.math.BigDecimal.valueOf(12)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingPolicy").value("BATCH"));

        mvc.perform(post("/api/v1/products/" + productId + "/deactivate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        org.junit.jupiter.api.Assertions.assertThrows(ConflictException.class,
                () -> productService.assertActiveForNewTransaction(productId));

        mvc.perform(post("/api/v1/products/" + productId + "/activate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> productService.assertActiveForNewTransaction(productId));

        MvcResult audit = mvc.perform(get("/api/v1/audit-events")
                        .param("entityType", "PRODUCT")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        var items = tree(audit).get("items");
        java.util.List<String> actions = new java.util.ArrayList<>();
        items.forEach(item -> actions.add(item.get("action").asText()));
        org.junit.jupiter.api.Assertions.assertTrue(actions.contains("PRODUCT_CREATED"));
        org.junit.jupiter.api.Assertions.assertTrue(actions.contains("PRODUCT_UPDATED"));
        org.junit.jupiter.api.Assertions.assertTrue(actions.contains("PRODUCT_DEACTIVATED"));
        org.junit.jupiter.api.Assertions.assertEquals("catalogadmin",
                items.get(0).get("actorUsername").asText());
        org.junit.jupiter.api.Assertions.assertTrue(items.get(0).has("correlationId"));

        mvc.perform(delete("/api/v1/products/" + productId).header("Authorization", "Bearer " + token))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete("/api/v1/audit-events/1").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void categoryReferencedByProductsCannotBeDeactivated() throws Exception {
        String token = createAdminAndLogin("catadmin");
        Long categoryId = createCategory(token, "SPIRITS");
        Long unitId = createUnit(token, "LITRE");
        createProduct(token, "BEB-SPIRIT-001", categoryId, unitId);

        mvc.perform(post("/api/v1/categories/" + categoryId + "/deactivate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
    }

    private String createAdminAndLogin(String username) throws Exception {
        createAdmin(username);
        return login(username, "AdminPass1234!");
    }
}
