package com.enterprise.platform.common.json;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer;
import tools.jackson.databind.module.SimpleModule;

/** Jackson 3 (Spring Boot 4) serialization rules shared by all web responses. */
@Configuration
public class JacksonConfiguration {

  public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss.SSS";

  @Bean
  public JsonMapperBuilderCustomizer enterpriseJacksonCustomizer() {
    return builder -> {
      builder.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
      SimpleModule module = new SimpleModule("enterprise-platform-common");
      module.addSerializer(Long.class, LongToStringSerializer.INSTANCE);
      module.addSerializer(
          LocalDateTime.class,
          new LocalDateTimeSerializer(DateTimeFormatter.ofPattern(DATE_TIME_PATTERN)));
      builder.addModule(module);
    };
  }
}
