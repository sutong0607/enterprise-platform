package com.enterprise.platform.admin.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Stage 15-3 demo data entry point. Disabled by default: only the explicit {@code
 * DEMO_SEED_ENABLED=true} switch turns it on. The seed lives entirely in admin-api and is never
 * part of Flyway's {@code db/migration} path, so production databases are untouched.
 */
@Component
public class DemoSeedRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoSeedRunner.class);

  private final DemoDataSeeder seeder;

  @Value("${DEMO_SEED_ENABLED:false}")
  private boolean enabled;

  @Value("${DEMO_SEED_REBUILD:false}")
  private boolean rebuild;

  public DemoSeedRunner(DemoDataSeeder seeder) {
    this.seeder = seeder;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!enabled) {
      log.info("DEMO_SEED_DISABLED (set DEMO_SEED_ENABLED=true to seed the demo database)");
      return;
    }
    log.info("DEMO_SEED_START rebuild={}", rebuild);
    try {
      seeder.seedAll(rebuild);
    } catch (RuntimeException ex) {
      log.error("DEMO_SEED_FAILED", ex);
      throw ex;
    }
    log.info("DEMO_SEED_DONE rebuild={}", rebuild);
  }
}
