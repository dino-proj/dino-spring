// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;
import cn.dinodev.sql.dialect.Dialect;
import cn.dinodev.sql.dialect.PostgreSQLDialect;
import cn.dinodev.sql.naming.NamingConversion;

/**
 * 测试配置：默认 H2（PostgreSQL 模式）；设置环境变量 {@code DINO_IT_PG_URL}（及 {@code DINO_IT_PG_PASSWORD}）时
 * 连接真实 PostgreSQL，使用原生 jsonb 列的 {@code dino-data-test-pg.sql}。
 */
@Configuration
@EnableTransactionManagement
@EnableDinoDataJdbc(basePackageClasses = TestDataConfig.class)
public class TestDataConfig {

  /**
   * @return 数据源
   */
  @Bean
  public DataSource dataSource() {
    final String pgUrl = System.getenv("DINO_IT_PG_URL");
    if (pgUrl != null && !pgUrl.isBlank()) {
      final DriverManagerDataSource pg = new DriverManagerDataSource(pgUrl,
          System.getenv().getOrDefault("DINO_IT_PG_USER", "postgres"), System.getenv("DINO_IT_PG_PASSWORD"));
      new ResourceDatabasePopulator(new ClassPathResource("dino-data-test-pg.sql")).execute(pg);
      return pg;
    }
    final DriverManagerDataSource ds = new DriverManagerDataSource(
        "jdbc:h2:mem:dino_data;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
    new ResourceDatabasePopulator(new ClassPathResource("dino-data-test.sql")).execute(ds);
    return ds;
  }

  /**
   * @param dataSource 数据源
   * @return JdbcTemplate
   */
  @Bean
  public JdbcTemplate jdbcTemplate(final DataSource dataSource) {
    return new JdbcTemplate(dataSource);
  }

  /**
   * @param dataSource 数据源
   * @return 事务管理器
   */
  @Bean
  public PlatformTransactionManager transactionManager(final DataSource dataSource) {
    return new DataSourceTransactionManager(dataSource);
  }

  /**
   * Grade 与字符串互转（注册后按字符串列存取）。
   *
   * @return 转换器
   */
  @Bean
  public GenericConverter gradeConverter() {
    return new GenericConverter() {
      @Override
      public java.util.Set<ConvertiblePair> getConvertibleTypes() {
        return java.util.Set.of(new ConvertiblePair(Note.Grade.class, String.class),
            new ConvertiblePair(String.class, Note.Grade.class));
      }

      @Override
      public Object convert(final Object source, final TypeDescriptor sourceType, final TypeDescriptor targetType) {
        if (source instanceof Note.Grade grade) {
          return grade.getCode();
        }
        return java.util.Arrays.stream(Note.Grade.values()).filter(g -> g.getCode().equals(source)).findFirst()
            .orElse(null);
      }
    };
  }

  /**
   * H2 无法自动识别方言，使用 PostgreSQL 方言。
   *
   * @return 方言
   */
  @Bean
  public Dialect dialect() {
    return new PostgreSQLDialect(16, NamingConversion.ofSnake());
  }
}
