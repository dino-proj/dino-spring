// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.it;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import cn.dinodev.spring.core.converts.ScopeToStringConverter;
import cn.dinodev.spring.core.converts.StringToScopeConverter;
import cn.dinodev.spring.core.flyway.migration.V2_2__DinoSpringCore;
import cn.dinodev.spring.core.it.Fixtures.ItCategoryRepository;
import cn.dinodev.spring.core.it.Fixtures.ItCategoryService;
import cn.dinodev.spring.core.it.Fixtures.ItConfigRepository;
import cn.dinodev.spring.core.it.Fixtures.ItConfigService;
import cn.dinodev.spring.core.modules.iam.IamService;
import cn.dinodev.spring.core.modules.login.config.LoginModuleProperties;
import cn.dinodev.spring.core.modules.wallet.WalletService;
import cn.dinodev.spring.core.security.config.SecurityProperties;
import cn.dinodev.spring.core.sys.dictionary.impl.DictionaryServiceImpl;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;

/**
 * core 集成测试上下文：真实 PostgreSQL（{@code DINO_IT_PG_URL}）+ core 全部仓库 + 被测服务。
 */
@Configuration
@EnableTransactionManagement(proxyTargetClass = true)
@EnableDinoDataJdbc(basePackages = "cn.dinodev.spring.core")
@Import({ TokenService.class, WalletService.class, IamService.class, DictionaryServiceImpl.class,
    V2_2__DinoSpringCore.class, ScopeToStringConverter.class, StringToScopeConverter.class })
public class CoreItConfig {

  @Bean
  DataSource dataSource() {
    final var ds = new DriverManagerDataSource(System.getenv("DINO_IT_PG_URL"),
        System.getenv().getOrDefault("DINO_IT_PG_USER", "postgres"), System.getenv("DINO_IT_PG_PASSWORD"));
    final var jdbc = new JdbcTemplate(ds);
    SchemaGenerator.ddl("cn.dinodev.spring.core").forEach(jdbc::execute);
    jdbc.execute("DROP TABLE IF EXISTS sys_app_client_tenant_rel");
    jdbc.execute("CREATE TABLE sys_app_client_tenant_rel (app_client_id VARCHAR, tenant_id VARCHAR)");
    return ds;
  }

  @Bean
  JdbcTemplate jdbcTemplate(final DataSource dataSource) {
    return new JdbcTemplate(dataSource);
  }

  @Bean
  PlatformTransactionManager transactionManager(final DataSource dataSource) {
    return new DataSourceTransactionManager(dataSource);
  }

  @Bean
  LoginModuleProperties loginModuleProperties() {
    final var props = new LoginModuleProperties();
    props.setToken(new LoginModuleProperties.TokenProperties());
    return props;
  }

  @Bean
  SecurityProperties securityProperties() {
    return new SecurityProperties();
  }

  @Bean
  ItCategoryService itCategoryService(final ItCategoryRepository repository) {
    return new ItCategoryService(repository);
  }

  @Bean
  ItConfigService itConfigService(final ItConfigRepository repository) {
    return new ItConfigService(repository);
  }
}
