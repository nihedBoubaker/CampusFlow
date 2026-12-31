package com.campusflow.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    // Déclare le schéma de sécurité bearerAuth (JWT) pour que le bouton Authorize de Swagger UI ajoute le jeton à chaque requête.
    public OpenAPI campusflowOpenApi(@Value("${spring.application.name:campusflow-service}") String applicationName) {
        return new OpenAPI()
                .info(new Info()
                        .title("CampusFlow - " + applicationName)
                        .version("1.0.0")
                        .description("REST API of the CampusFlow microservice '" + applicationName
                                + "'. Obtain a JWT token with POST /api/auth/login on auth-service, then click "
                                + "Authorize and paste the token to test secured endpoints.")
                        .contact(new Contact().name("CampusFlow")))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Paste the JWT token only (Swagger UI adds the 'Bearer ' prefix)")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
