package com.bebone.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI beboneOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("BEBONE API")
                        .version("v1")
                        .description("Operational platform API for BEB Wine Company Limited. Milestones 3-5: "
                                + "authentication, RBAC, location scope, master data, catalogue, warehouse access, "
                                + "append-only stock ledger, stock operations, balances, audit, and procurement "
                                + "(suppliers, requisitions, purchase orders, goods receipts, and reports)."))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
