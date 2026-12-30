package com.bebone;

import com.bebone.users.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthenticationIntegrationTest extends IntegrationTestBase {

    @Test
    void healthAndOpenApiArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("BEBONE API"));
    }

    @Test
    void anonymousAccessIsDeniedWithConsistentErrorFormat() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/products"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        var body = tree(result);
        org.junit.jupiter.api.Assertions.assertEquals("UNAUTHENTICATED", body.get("code").asText());
        org.junit.jupiter.api.Assertions.assertTrue(body.has("correlationId"));
        org.junit.jupiter.api.Assertions.assertNotNull(result.getResponse().getHeader("X-Correlation-Id"));
    }

    @Test
    void invalidPasswordIsRejectedAndUsesAdaptiveHash() throws Exception {
        createAdmin("authadmin");
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.LoginRequest("authadmin", "WrongPass123!"))))
                .andExpect(status().isUnauthorized())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals("UNAUTHENTICATED", tree(result).get("code").asText());

        var stored = users.findByUsernameIgnoreCase("authadmin").orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(stored.getPasswordHash().startsWith("$2"));
        org.junit.jupiter.api.Assertions.assertNotEquals("AdminPass1234!", stored.getPasswordHash());
    }

    @Test
    void refreshRotatesTokensAndLogoutInvalidatesAccessToken() throws Exception {
        createAdmin("tokenadmin");
        String refresh = refreshToken("tokenadmin", "AdminPass1234!");
        MvcResult refreshed = mvc.perform(post("/api/v1/auth/refresh")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.RefreshRequest(refresh))))
                .andExpect(status().isOk())
                .andReturn();
        String newAccess = tree(refreshed).get("accessToken").asText();
        String newRefresh = tree(refreshed).get("refreshToken").asText();
        org.junit.jupiter.api.Assertions.assertNotEquals(refresh, newRefresh);

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + newAccess))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/refresh")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.RefreshRequest(refresh))))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + newAccess)
                        .contentType("application/json")
                        .content(json(new com.bebone.security.RefreshRequest(newRefresh))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + newAccess))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void disabledUserCannotLoginOrUseIssuedToken() throws Exception {
        String adminToken = bootstrapToken();
        String userId = createUser("disableduser", "DisabledPass123!",
                "SALES_OFFICER", UserRole.ScopeType.GLOBAL, null);
        String token = login("disableduser", "DisabledPass123!");

        mvc.perform(post("/api/v1/users/" + userId + "/deactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.LoginRequest("disableduser", "DisabledPass123!"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRateLimitReturnsTooManyRequests() throws Exception {
        createAdmin("limituser");
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/v1/auth/login")
                            .contentType("application/json")
                            .content(json(new com.bebone.security.LoginRequest("limituser", "BadPass123!"))))
                    .andExpect(status().isUnauthorized());
        }
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json(new com.bebone.security.LoginRequest("limituser", "AdminPass1234!"))))
                .andExpect(status().isTooManyRequests())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals("TOO_MANY_REQUESTS", tree(result).get("code").asText());
    }
}
