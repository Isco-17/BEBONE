package com.bebone;

import com.bebone.catalog.ProductRequest;
import com.bebone.security.AuthDtos;
import com.bebone.security.LoginRequest;
import com.bebone.security.TotpService;
import com.bebone.users.UserDtos;
import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class Milestone3HardeningIntegrationTest extends IntegrationTestBase {
    @Autowired private TotpService totpService;

    @Test
    void roleAndPermissionMatrixManagementAndImmediateEffect() throws Exception {
        String admin = createAdminAndLogin("m3roleadmin");
        Long officerId = Long.valueOf(createUser("roleofficer", "OfficerPass123!",
                "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null));

        mvc.perform(get("/api/v1/permissions").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'role:manage')]").exists());

        MvcResult created = mvc.perform(post("/api/v1/roles")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new UserDtos.CreateRoleRequest("store_viewer", "Store Viewer",
                                "Custom viewer", List.of("catalog:read", "inventory:read")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("STORE_VIEWER"))
                .andReturn();
        long roleId = tree(created).get("id").asLong();

        Long userId = Long.valueOf(createUser("customroleuser", "CustomPass123!",
                "STORE_VIEWER", UserRole.ScopeType.GLOBAL, null));
        assertNotNull(userId);
        String userToken = login("customroleuser", "CustomPass123!");
        mvc.perform(get("/api/v1/products").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        mvc.perform(put("/api/v1/roles/" + roleId + "/permissions")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new UserDtos.RolePermissionsRequest(List.of("sales:read")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("sales:read"));

        mvc.perform(get("/api/v1/products").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/customers").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk());

        String officerToken = login("roleofficer", "OfficerPass123!");
        mvc.perform(post("/api/v1/roles")
                        .header("Authorization", "Bearer " + officerToken)
                        .contentType("application/json")
                        .content(json(new UserDtos.CreateRoleRequest("bad_role", "Bad", null, List.of("catalog:read")))))
                .andExpect(status().isForbidden());
        assertTrue(users.findById(officerId).isPresent());

        MvcResult roles = mvc.perform(get("/api/v1/roles").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        long sysAdminRoleId = 0;
        for (var node : tree(roles)) {
            if ("SYSTEM_ADMINISTRATOR".equals(node.get("code").asText())) sysAdminRoleId = node.get("id").asLong();
        }
        mvc.perform(put("/api/v1/roles/" + sysAdminRoleId + "/permissions")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new UserDtos.RolePermissionsRequest(List.of("catalog:read")))))
                .andExpect(status().isConflict());
    }

    @Test
    void userUpdateAndPasswordChangesRevokeExistingSessions() throws Exception {
        String admin = createAdminAndLogin("m3pwdadmin");
        String userId = createUser("pwduser01", "OldPassword123!",
                "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);

        mvc.perform(put("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new UserDtos.UpdateUserRequest("newmail@example.test", "Updated Name"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("newmail@example.test"))
                .andExpect(jsonPath("$.fullName").value("Updated Name"));

        String userId2 = createUser("pwduser02", "OtherPass1234!",
                "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        mvc.perform(put("/api/v1/users/" + userId2)
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new UserDtos.UpdateUserRequest("newmail@example.test", "Conflict Name"))))
                .andExpect(status().isConflict());

        String oldAccess = login("pwduser01", "OldPassword123!");
        String oldRefresh = refreshToken("pwduser01", "OldPassword123!");

        mvc.perform(post("/api/v1/users/" + userId + "/password")
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new AuthDtos.ChangePasswordRequest(null, "AdminSetPass123!"))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").contentType("application/json")
                        .content(json(Map.of("refreshToken", oldRefresh))))
                .andExpect(status().isUnauthorized());

        String token1 = login("pwduser01", "AdminSetPass123!");
        mvc.perform(post("/api/v1/users/" + userId + "/password")
                        .header("Authorization", "Bearer " + token1)
                        .contentType("application/json")
                        .content(json(new AuthDtos.ChangePasswordRequest("WrongCurrent1!", "SelfNewPass123!"))))
                .andExpect(status().isBadRequest());

        String user2Token = login("pwduser02", "OtherPass1234!");
        mvc.perform(post("/api/v1/users/" + userId + "/password")
                        .header("Authorization", "Bearer " + user2Token)
                        .contentType("application/json")
                        .content(json(new AuthDtos.ChangePasswordRequest("OtherPass1234!", "HijackPass123!"))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/users/" + userId + "/password")
                        .header("Authorization", "Bearer " + token1)
                        .contentType("application/json")
                        .content(json(new AuthDtos.ChangePasswordRequest("AdminSetPass123!", "SelfNewPass123!"))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token1))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("pwduser01", "SelfNewPass123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void passwordResetFlowIsNonEnumeratingAndSingleUse() throws Exception {
        createUser("pwreset01", "OriginalPass123!", "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        String originalRefresh = refreshToken("pwreset01", "OriginalPass123!");

        MvcResult forgot = mvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType("application/json")
                        .content(json(new AuthDtos.PasswordForgotRequest("pwreset01"))))
                .andExpect(status().isOk()).andReturn();
        String rawToken = tree(forgot).get("resetToken").asText();
        assertFalse(rawToken.isBlank());

        MvcResult unknownForgot = mvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType("application/json")
                        .content(json(new AuthDtos.PasswordForgotRequest("nobody-here-999"))))
                .andExpect(status().isOk()).andReturn();
        assertTrue(tree(unknownForgot).get("resetToken").isNull());
        assertEquals(tree(forgot).get("message").asText(), tree(unknownForgot).get("message").asText());

        List<String> hashes = jdbc.queryForList("SELECT token_hash FROM password_reset_tokens", String.class);
        assertFalse(hashes.isEmpty());
        assertFalse(hashes.contains(rawToken));

        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType("application/json")
                        .content(json(new AuthDtos.PasswordResetRequest(rawToken, "short"))))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType("application/json")
                        .content(json(new AuthDtos.PasswordResetRequest(rawToken, "BrandNewPass123!"))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/password/reset")
                        .contentType("application/json")
                        .content(json(new AuthDtos.PasswordResetRequest(rawToken, "AnotherPass123!"))))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/auth/refresh").contentType("application/json")
                        .content(json(Map.of("refreshToken", originalRefresh))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("pwreset01", "OriginalPass123!"))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("pwreset01", "BrandNewPass123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void totpMfaEnrollmentChallengeAndDisableFlow() throws Exception {
        createUser("mfauser01", "MfaPassWord1234", "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        String token = login("mfauser01", "MfaPassWord1234");

        MvcResult enroll = mvc.perform(post("/api/v1/auth/mfa/enroll")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        String secret = tree(enroll).get("secret").asText();
        assertTrue(tree(enroll).get("otpauthUri").asText().contains(secret));

        mvc.perform(post("/api/v1/auth/mfa/verify")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new AuthDtos.MfaCodeRequest("000000"))))
                .andExpect(status().isBadRequest());

        String code = totpService.codeFor(secret, Instant.now().getEpochSecond());
        mvc.perform(post("/api/v1/auth/mfa/verify")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(json(new AuthDtos.MfaCodeRequest(code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaEnabled").value(true));

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("mfauser01", "MfaPassWord1234"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("mfauser01", "MfaPassWord1234", "999999"))))
                .andExpect(status().isUnauthorized());

        String freshCode = totpService.codeFor(secret, Instant.now().getEpochSecond());
        MvcResult mfaLogin = mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("mfauser01", "MfaPassWord1234", freshCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String mfaToken = tree(mfaLogin).get("accessToken").asText();

        mvc.perform(post("/api/v1/auth/mfa/disable")
                        .header("Authorization", "Bearer " + mfaToken)
                        .contentType("application/json")
                        .content(json(new AuthDtos.MfaCodeRequest(freshCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaEnabled").value(false));

        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(new LoginRequest("mfauser01", "MfaPassWord1234"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void catalogueLifecycleUomCategoryProductPatchAndLocationCycles() throws Exception {
        String admin = createAdminAndLogin("m3catadmin");
        Long cat = createCategory(admin, "CATM3A");
        Long pk1 = createUnit(admin, "PK1M3");
        Long pk2 = createUnit(admin, "PK2M3");

        Long prod1 = createProduct(admin, "SKU-M3-PK1", cat, pk1);
        mvc.perform(post("/api/v1/units-of-measure/" + pk1 + "/deactivate")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/units-of-measure/" + pk2 + "/deactivate")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(post("/api/v1/products").header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new ProductRequest("SKU-M3-INACTIVE-UOM", "Test", null, cat, pk2))))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/units-of-measure?active=false").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mvc.perform(post("/api/v1/units-of-measure/" + pk2 + "/activate")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        mvc.perform(patch("/api/v1/products/" + prod1)
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new ProductRequest("SKU-M3-PK1", "Renamed M3 Product", "updated",
                                cat, pk2, com.bebone.catalog.Product.TrackingPolicy.LOT, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed M3 Product"))
                .andExpect(jsonPath("$.trackingPolicy").value("LOT"));

        mvc.perform(get("/api/v1/products?trackingPolicy=LOT").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(prod1));

        mvc.perform(delete("/api/v1/products/" + prod1).header("Authorization", "Bearer " + admin))
                .andExpect(status().isMethodNotAllowed());

        MvcResult a = mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "CATROOT1", "name", "Root A"))))
                .andExpect(status().isCreated()).andReturn();
        long catA = tree(a).get("id").asLong();
        MvcResult b = mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "CATSUB1", "name", "Sub B", "parentId", catA))))
                .andExpect(status().isCreated()).andReturn();
        long catB = tree(b).get("id").asLong();
        MvcResult c = mvc.perform(post("/api/v1/categories").header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("code", "CATLEAF1", "name", "Leaf C", "parentId", catB))))
                .andExpect(status().isCreated()).andReturn();
        long catC = tree(c).get("id").asLong();

        mvc.perform(put("/api/v1/categories/" + catA).header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(Map.of("name", "Root A", "parentId", catC))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/v1/categories/" + catC + "/deactivate").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(post("/api/v1/categories/" + catC + "/activate").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));

        Long l1 = createLocation(admin, "LOCM3A");
        MvcResult l2Res = mvc.perform(post("/api/v1/locations").header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.CreateLocationRequest(
                                "LOCM3B", "Loc B", "BRANCH", l1))))
                .andExpect(status().isCreated()).andReturn();
        long l2 = tree(l2Res).get("id").asLong();
        mvc.perform(put("/api/v1/locations/" + l1).header("Authorization", "Bearer " + admin)
                        .contentType("application/json")
                        .content(json(new com.bebone.locations.LocationDtos.UpdateLocationRequest(
                                "Loc A", "BRANCH", l2))))
                .andExpect(status().isConflict());
    }

    @Test
    void auditEventsHaveHashChainAndDatabaseImmutabilityTrigger() throws Exception {
        String admin = createAdminAndLogin("m3auditadmin");
        createCategory(admin, "AUDCAT3");

        MvcResult integrity = mvc.perform(get("/api/v1/audit-events/verify-integrity")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andReturn();
        assertTrue(tree(integrity).get("checkedEvents").asLong() >= 2);

        MvcResult events = mvc.perform(get("/api/v1/audit-events?size=10")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        var first = tree(events).get("items").get(0);
        assertFalse(first.get("entryHash").asText().isBlank());
        assertNotNull(first.get("prevHash"));

        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE audit_events SET summary = 'tampered' WHERE id = (SELECT min(id) FROM audit_events)"));
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "DELETE FROM audit_events WHERE id = (SELECT min(id) FROM audit_events)"));

        mvc.perform(get("/api/v1/audit-events/verify-integrity")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));
    }

    @Test
    void securityHeadersAndParameterValidationErrors() throws Exception {
        MvcResult anon = mvc.perform(get("/api/v1/products")).andExpect(status().isUnauthorized()).andReturn();
        assertEquals("nosniff", anon.getResponse().getHeader("X-Content-Type-Options"));
        assertEquals("DENY", anon.getResponse().getHeader("X-Frame-Options"));
        assertNotNull(anon.getResponse().getHeader("Strict-Transport-Security"));
        assertEquals("no-referrer", anon.getResponse().getHeader("Referrer-Policy"));
        assertNotNull(anon.getResponse().getHeader("Permissions-Policy"));

        String admin = createAdminAndLogin("m3hdradmin");
        mvc.perform(get("/api/v1/prices/quote").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.priceListId").exists());
    }
}
