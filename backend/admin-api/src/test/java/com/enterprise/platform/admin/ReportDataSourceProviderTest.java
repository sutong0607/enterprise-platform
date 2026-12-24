package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.enterprise.platform.report.config.ReportProperties;
import com.enterprise.platform.report.config.ReportProperties.ReadOnlyDataSource;
import com.enterprise.platform.report.service.ReportDataSourceProvider;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Unit tests for REPORT_DB_* read-only datasource selection and primary fallback. */
class ReportDataSourceProviderTest {

  @Test
  void fallsBackToPrimaryWhenReportDbNotConfigured() {
    DriverManagerDataSource primary =
        new DriverManagerDataSource(
            "jdbc:h2:mem:s11_primary_ds;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    ReportDataSourceProvider provider =
        new ReportDataSourceProvider(primary, properties("", "", ""));
    try {
      assertThat(provider.activeName()).isEqualTo("primary");
      assertThat(provider.active()).isSameAs(primary);
      assertThat(provider.configured()).isFalse();
      assertThat(provider.info().active()).isEqualTo("primary");
      assertThat(provider.info().url()).isNull();
    } finally {
      provider.close();
    }
  }

  @Test
  void usesIndependentReportDbWhenConfigured() throws Exception {
    DriverManagerDataSource primary =
        new DriverManagerDataSource(
            "jdbc:h2:mem:s11_primary_ds2;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    String reportUrl = "jdbc:h2:mem:s11_report_readonly;MODE=MySQL;DB_CLOSE_DELAY=-1";
    ReportDataSourceProvider provider =
        new ReportDataSourceProvider(primary, properties(reportUrl, "sa", "org.h2.Driver"));
    try {
      assertThat(provider.activeName()).isEqualTo("report");
      assertThat(provider.configured()).isTrue();
      assertThat(provider.info().url()).isEqualTo(reportUrl);
      assertThat(provider.active()).isNotSameAs(primary);
      try (Connection connection = provider.active().getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute("CREATE TABLE marker (id BIGINT PRIMARY KEY, v VARCHAR(32))");
        statement.execute("INSERT INTO marker (id, v) VALUES (1, 'report-source')");
        try (ResultSet rs = statement.executeQuery("SELECT v FROM marker WHERE id = 1")) {
          assertThat(rs.next()).isTrue();
          assertThat(rs.getString(1)).isEqualTo("report-source");
        }
      }
      // the primary datasource is a different database: the marker table does not exist there
      assertThatThrownBy(
              () -> {
                try (Connection connection = primary.getConnection();
                    Statement statement = connection.createStatement()) {
                  statement.executeQuery("SELECT * FROM marker");
                }
              })
          .hasMessageContaining("MARKER");
    } finally {
      provider.close();
    }
  }

  private ReportProperties properties(String url, String username, String driver) {
    ReadOnlyDataSource ds =
        new ReadOnlyDataSource(url, "", 3306, "", username, "", driver == null ? "" : driver, 2);
    return new ReportProperties(
        15,
        1,
        60,
        1000,
        5000,
        8,
        3600,
        200,
        300,
        false,
        "memory",
        List.of("crm_", "sys_"),
        List.of("sys_user"),
        ds);
  }
}
