// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.autoconfig;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.ConversionService;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import tools.jackson.databind.json.JsonMapper;

import cn.dinodev.spring.data.domain.IdGenerator;
import cn.dinodev.spring.data.jdbc.JsonParameterMode;
import cn.dinodev.spring.data.jdbc.ValueCodec;
import cn.dinodev.spring.data.repository.support.RepositoryContext;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.TenantNaming;
import cn.dinodev.sql.dialect.Dialect;
import lombok.extern.slf4j.Slf4j;

/**
 * JDBC 数据访问基础设施：方言、值转换、仓库上下文与作用域传播。
 *
 * @author Cody Lu
 */
@Configuration(proxyBeanMethods = false)
@Slf4j
public class DinoDataJdbcConfiguration {

  /**
   * 根据连接自动识别方言；不支持自动识别的数据库（如测试用 H2）请自行声明 {@link Dialect} Bean。
   *
   * @param jdbcTemplate JdbcTemplate
   * @return 方言
   */
  @Bean
  @ConditionalOnMissingBean
  Dialect dialect(final JdbcTemplate jdbcTemplate) {
    final Dialect dialect = jdbcTemplate.execute((ConnectionCallback<Dialect>) Dialect::fromConnection);
    log.info("--->> database: setup dialect:{}", dialect.getClass().getSimpleName());
    return dialect;
  }

  /**
   * @param objectMapper JSON
   * @param conversionService 数据转换
   * @param jdbcTemplate JdbcTemplate
   * @return 值转换
   */
  @Bean
  @ConditionalOnMissingBean
  ValueCodec dinoValueCodec(final JsonMapper objectMapper,
      @Qualifier("dataConversionService") final ConversionService conversionService, final JdbcTemplate jdbcTemplate) {
    final String product = jdbcTemplate.execute(
        (ConnectionCallback<String>) con -> con.getMetaData().getDatabaseProductName());
    final boolean pg = product != null && product.toLowerCase(Locale.ROOT).contains("postgresql")
        && org.springframework.util.ClassUtils.isPresent("org.postgresql.util.PGobject", getClass().getClassLoader());
    return new ValueCodec(objectMapper, conversionService, pg ? JsonParameterMode.PG_OBJECT : JsonParameterMode.STRING);
  }

  /**
   * @return 租户物理命名策略
   */
  @Bean
  @ConditionalOnMissingBean
  TenantNaming tenantNaming() {
    return TenantNaming.defaults();
  }

  /**
   * @param jdbcTemplate JdbcTemplate
   * @param dialect 方言
   * @param codec 值转换
   * @param tenantNaming 租户命名
   * @param idGenerator 主键生成
   * @param insertNullColumns 插入时为空的列是否显式写入 NULL（与 Spring Data JDBC 一致），默认省略以使用数据库默认值
   * @param tenantOptional 是否允许没有租户，见 {@link DataScope#setTenantOptional(boolean)}
   * @return 仓库上下文
   */
  @Bean
  @ConditionalOnMissingBean
  RepositoryContext dinoRepositoryContext(final JdbcTemplate jdbcTemplate, final Dialect dialect,
      final ValueCodec codec, final TenantNaming tenantNaming, final IdGenerator idGenerator,
      @Value("${dino.spring.data.insert-null-columns:false}") final boolean insertNullColumns,
      @Value("${dino.spring.data.tenant-optional:false}") final boolean tenantOptional) {
    DataScope.setTenantOptional(tenantOptional);
    return new RepositoryContext(jdbcTemplate, dialect, codec, tenantNaming, idGenerator, insertNullColumns);
  }

  /**
   * @return 应用侧主键生成（默认 UUIDv7），可注册同类型 Bean 替换
   */
  @Bean
  @ConditionalOnMissingBean
  IdGenerator dinoIdGenerator() {
    return IdGenerator.uuidV7();
  }
}
