package com.enterprise.platform.search.config;

import com.enterprise.platform.search.service.ElasticsearchSearchEngine;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Registers search mappers and configuration properties. */
@Configuration
@MapperScan("com.enterprise.platform.search.mapper")
@EnableConfigurationProperties(SearchProperties.class)
public class SearchModuleConfig {

  @Bean
  @ConditionalOnProperty(prefix = "platform.search", name = "es-enabled", havingValue = "true")
  public ElasticsearchSearchEngine elasticsearchSearchEngine(
      SearchProperties properties, JsonMapper jsonMapper) {
    return new ElasticsearchSearchEngine(properties, jsonMapper);
  }
}
