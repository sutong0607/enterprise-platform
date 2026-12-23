package com.enterprise.platform.admin.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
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
                    "Stage 0 skeleton: health, API documentation and a placeholder endpoint only."));
  }
}
