package com.yourco.agro;

import com.yourco.agro.persistence.JpaSql;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.tool.schema.internal.script.MultiLineSqlScriptExtractor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;

@TestConfiguration(proxyBeanMethods = false)
@EnableTransactionManagement
@Import(JpaSql.class)
// Every module repository is available, as in the application context.
@EnableJpaRepositories(basePackageClasses = AgroApplication.class)
class JpaTestConfig {
  private static final List<String> MEMBERSHIP_MIGRATIONS = List.of("db/migration/V70__farm_membership_changes.sql",
    "db/migration/V71__farm_membership_status.sql");

  static LocalContainerEntityManagerFactoryBean database(String... scripts) throws IOException {
    StringBuilder schema = new StringBuilder();
    for (String script : scripts) {
      schema.append(new ClassPathResource(script).getContentAsString(UTF_8)).append('\n');
    }
    // Every permission check reads the status of the membership, so every schema needs it.
    for (String script : MEMBERSHIP_MIGRATIONS) {
      schema.append(new ClassPathResource(script).getContentAsString(UTF_8)).append('\n');
    }

    var factory = new LocalContainerEntityManagerFactoryBean();
    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
    factory.setPackagesToScan("com.yourco.agro");
    factory.setJpaPropertyMap(Map.of(
      "jakarta.persistence.jdbc.url", "jdbc:h2:mem:" + UUID.randomUUID(),
      "jakarta.persistence.jdbc.user", "sa",
      "jakarta.persistence.schema-generation.database.action", "create",
      "jakarta.persistence.schema-generation.create-source", "script",
      "jakarta.persistence.schema-generation.create-script-source", new StringReader(schema.toString()),
      "hibernate.hbm2ddl.import_files_sql_extractor", MultiLineSqlScriptExtractor.class.getName(),
      "hibernate.hbm2ddl.halt_on_error", true
    ));
    return factory;
  }

  @Bean
  JpaTransactionManager transactionManager(EntityManagerFactory factory) {
    return new JpaTransactionManager(factory);
  }
}
