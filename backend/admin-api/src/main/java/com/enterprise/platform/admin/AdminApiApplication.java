package com.enterprise.platform.admin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/** Entry point of the Enterprise Platform administration API. */
@SpringBootApplication(
    scanBasePackages = "com.enterprise.platform",
    exclude = UserDetailsServiceAutoConfiguration.class)
public class AdminApiApplication {

  public static void main(String[] args) {
    SpringApplication.run(AdminApiApplication.class, args);
  }
}
