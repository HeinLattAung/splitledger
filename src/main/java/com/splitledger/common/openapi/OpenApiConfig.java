package com.splitledger.common.openapi;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Describes the API for springdoc, which serves the spec at {@code /v3/api-docs} and
 * Swagger UI at {@code /swagger-ui.html}. Every operation requires a bearer token except
 * those that opt out with an empty {@code @SecurityRequirements}.
 */
@Configuration
public class OpenApiConfig {

    static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI splitLedgerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SplitLedger API")
                        .version("v1")
                        .description("""
                                Split shared expenses within groups, see who owes whom, and settle up.

                                To try authenticated endpoints: call POST /api/auth/login (or register), \
                                copy the token from the response, click Authorize and paste it.

                                Errors are RFC 7807 problem documents. POST expenses and settlements \
                                accept an optional Idempotency-Key header for safe retries."""))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
