// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.JdbcTemplate;

import cn.dinodev.spring.data.domain.IdGenerator;
import cn.dinodev.spring.data.jdbc.RowMappers;
import cn.dinodev.spring.data.jdbc.ValueCodec;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.spring.data.scope.TenantNaming;
import cn.dinodev.sql.dialect.Dialect;

/**
 * 仓库共享的基础设施。
 *
 * @param jdbc JdbcTemplate
 * @param dialect 方言
 * @param codec 值转换
 * @param rowMappers 行映射
 * @param tenantNaming 租户物理命名
 * @param idGenerator 应用侧主键生成（String / UUID 主键）
 * @param insertNullColumns 插入时是否为值为空的列显式写入 NULL；false 时省略这些列，由数据库默认值填充
 * @param cache 其他实体的仓库缓存（内部使用）
 * @author Cody Lu
 * @since 2026-12-17
 */
public record RepositoryContext(JdbcTemplate jdbc, Dialect dialect, ValueCodec codec, RowMappers rowMappers,
    TenantNaming tenantNaming, IdGenerator idGenerator, boolean insertNullColumns, Map<Class<?>, SimpleDinoRepository<?, ?>> cache) {

  /**
   * @param jdbc JdbcTemplate
   * @param dialect 方言
   * @param codec 值转换
   * @param tenantNaming 租户物理命名
   */
  public RepositoryContext(final JdbcTemplate jdbc, final Dialect dialect, final ValueCodec codec,
      final TenantNaming tenantNaming) {
    this(jdbc, dialect, codec, tenantNaming, IdGenerator.uuidV7());
  }

  /**
   * @param jdbc JdbcTemplate
   * @param dialect 方言
   * @param codec 值转换
   * @param tenantNaming 租户物理命名
   * @param idGenerator 应用侧主键生成
   */
  public RepositoryContext(final JdbcTemplate jdbc, final Dialect dialect, final ValueCodec codec,
      final TenantNaming tenantNaming, final IdGenerator idGenerator) {
    this(jdbc, dialect, codec, tenantNaming, idGenerator, false);
  }

  /**
   * @param jdbc JdbcTemplate
   * @param dialect 方言
   * @param codec 值转换
   * @param tenantNaming 租户物理命名
   * @param idGenerator 应用侧主键生成
   * @param insertNullColumns 插入时是否显式写入 NULL
   */
  public RepositoryContext(final JdbcTemplate jdbc, final Dialect dialect, final ValueCodec codec,
      final TenantNaming tenantNaming, final IdGenerator idGenerator, final boolean insertNullColumns) {
    this(jdbc, dialect, codec, new RowMappers(codec), tenantNaming, idGenerator, insertNullColumns,
        new ConcurrentHashMap<>());
  }

  /**
   * 获取任意实体的基础仓库（无自定义方法）。
   *
   * @param <T> 实体类型
   * @param entityClass 实体类
   * @return 仓库
   */
  @SuppressWarnings({ "unchecked", "rawtypes" })
  public <T> SimpleDinoRepository<T, Object> repositoryFor(final Class<T> entityClass) {
    return (SimpleDinoRepository<T, Object>) cache.computeIfAbsent(entityClass, c -> {
      final var id = EntityMeta.of(c).getIdColumn();
      return new SimpleDinoRepository(c, id == null ? Object.class : id.javaType(), this);
    });
  }
}
