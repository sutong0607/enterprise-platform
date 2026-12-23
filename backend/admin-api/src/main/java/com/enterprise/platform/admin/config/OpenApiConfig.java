package com.enterprise.platform.admin.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** springdoc metadata; the generated document is served at {@code /v3/api-docs}. */
@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI enterpriseOpenApi(@Value("${info.app.version:0.1.0-SNAPSHOT}") String version) {
    return new OpenAPI()
        .info(
            new Info()
                .title("Enterprise Platform Admin API")
                .version(version)
                .description(
                    "Enterprise Platform Admin API (Stage 4 RBAC, organization/menu and data scope)."))
        .components(
            new Components()
                .addSecuritySchemes(
                    "bearerAuth",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Stage 3 接入 JWT 后使用 Bearer Access Token")))
        .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
  }

  @Bean
  public GroupedOpenApi platformOpenApi() {
    return GroupedOpenApi.builder()
        .group("platform")
        .displayName("Platform")
        .pathsToMatch("/auth/**", "/system/**", "/placeholder/**", "/test/**")
        .build();
  }

  @Bean
  public GroupedOpenApi workflowOpenApi() {
    return GroupedOpenApi.builder()
        .group("workflow")
        .displayName("Workflow")
        .pathsToMatch("/workflow/**")
        .build();
  }

  @Bean
  public GroupedOpenApi crmOpenApi() {
    return GroupedOpenApi.builder().group("crm").displayName("CRM").pathsToMatch("/crm/**").build();
  }
}
