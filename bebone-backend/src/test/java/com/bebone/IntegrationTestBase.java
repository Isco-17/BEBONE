package com.bebone;

import com.bebone.users.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ContextConfiguration(initializers = IntegrationTestBase.DatasourceInitializer.class)
public abstract class IntegrationTestBase {
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("bebone_test")
            .withUsername("bebone_test")
            .withPassword("bebone_test");

    static {
        POSTGRES.start();
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected UserRepository users;
    @Autowired protected JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("""
                TRUNCATE TABLE report_export_jobs, distribution_audit_events,
                    return_case_lines, return_cases,
                    proof_of_delivery, delivery_attempt_lines, delivery_attempts,
                    consignment_lines, consignments,
                    fulfilment_task_lines, fulfilment_tasks,
                    audit_events, password_reset_tokens, procurement_approval_events,
                    payment_references, invoices,
                    sales_order_approval_events, sales_order_lines, sales_orders, product_prices, price_lists, customers,
                    goods_receipt_lines, goods_receipts,
                    purchase_order_lines, purchase_orders,
                    purchase_requisition_lines, purchase_requisitions,
                    supplier_products, suppliers,
                    stock_movements, stock_balances, inventory_operations,
                    stock_transfer_lines, stock_transfers, stock_count_lines, stock_counts,
                    inventory_lots, inventory_approval_events, product_uom_conversions,
                    warehouse_stock_thresholds, storage_locations, user_warehouse_access,
                    refresh_tokens, user_roles, users, locations, warehouses, products,
                    categories, units_of_measure
                RESTART IDENTITY CASCADE
                """);
    }

    public static class DatasourceInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            TestPropertyValues.of(
                    "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                    "spring.datasource.username=" + POSTGRES.getUsername(),
                    "spring.datasource.password=" + POSTGRES.getPassword(),
                    "bebone.security.jwt-secret=integration-test-signing-secret-at-least-32-chars",
                    "bebone.security.login-rate-limit-per-minute=3",
                    "bebone.security.api-rate-limit-per-minute=1000000",
                    "bebone.security.bootstrap.enabled=false"
            ).applyTo(context.getEnvironment());
        }
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode tree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return tree(result).get("accessToken").asText();
    }

    protected String refreshToken(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return tree(result).get("refreshToken").asText();
    }

    protected String createAdmin(String username) throws Exception {
        return createUser(username, "AdminPass1234!",
                "SYSTEM_ADMINISTRATOR", com.bebone.users.UserRole.ScopeType.GLOBAL, null);
    }

    protected String createAdminAndLogin(String username) throws Exception {
        createAdmin(username);
        return login(username, "AdminPass1234!");
    }

    protected String createUser(String username, String password, String roleCode,
                                com.bebone.users.UserRole.ScopeType scopeType, Long scopeId) throws Exception {
        var assignment = new com.bebone.users.UserDtos.RoleAssignmentRequest(roleCode, scopeType, scopeId);
        var request = new com.bebone.users.UserDtos.CreateUserRequest(
                username, username + "@example.test", "Test User " + username, password, java.util.List.of(assignment));
        MvcResult result = mvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + bootstrapToken())
                        .contentType("application/json")
                        .content(json(request)))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asText();
    }

    private static String cachedBootstrapToken;

    protected String bootstrapToken() throws Exception {
        if (users.findByUsernameIgnoreCase("bootadmin").isEmpty()) {
            var encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4);
            var roleRepo = context.getBean(com.bebone.users.RoleRepository.class);
            var userRepo = context.getBean(com.bebone.users.UserRepository.class);
            var userRoleRepo = context.getBean(com.bebone.users.UserRoleRepository.class);
            var user = userRepo.save(new com.bebone.users.User("bootadmin", null,
                    encoder.encode("BootAdminPass123!"), "Bootstrap Administrator"));
            userRoleRepo.save(new com.bebone.users.UserRole(user,
                    roleRepo.findByCode("SYSTEM_ADMINISTRATOR").orElseThrow(),
                    com.bebone.users.UserRole.ScopeType.GLOBAL, null));
        }
        if (cachedBootstrapToken == null) {
            cachedBootstrapToken = login("bootadmin", "BootAdminPass123!");
        }
        return cachedBootstrapToken;
    }

    @Autowired protected org.springframework.context.ApplicationContext context;

    protected Long createCategory(String token, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.CategoryDtos.CreateCategoryRequest(code, "Category " + code, null))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    protected Long createUnit(String token, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/units-of-measure")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.UnitOfMeasureDtos.CreateUnitRequest(code, "Unit " + code, "count"))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    protected Long createProduct(String token, String sku, Long categoryId, Long uomId) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.catalog.ProductRequest(sku, "Product " + sku,
                                "Synthetic test product", categoryId, uomId))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    protected Long createLocation(String token, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/locations")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateLocationRequest(
                                code, "Location " + code, "BRANCH", null))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }

    protected Long createWarehouse(String token, Long locationId, String code, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateWarehouseRequest(
                                locationId, code, name, "Synthetic " + name, "Lira, Uganda"))))
                .andExpect(status().isCreated())
                .andReturn();
        return tree(result).get("id").asLong();
    }
}
