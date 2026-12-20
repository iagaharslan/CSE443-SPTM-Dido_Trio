package edu.gtu.sptm.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI document at /v3/api-docs, Swagger UI at /swagger-ui.html (NFR-13). */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI sptmOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SPTM API")
                        .version("v1")
                        .description("Smart Personal Task Manager - CSE443 term project backend. "
                                + "Log in via /api/v1/auth/login, then press 'Authorize' and paste the accessToken."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
