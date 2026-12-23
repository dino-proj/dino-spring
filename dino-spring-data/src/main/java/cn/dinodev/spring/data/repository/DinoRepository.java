// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.sql.SqlBuilder;
import cn.dinodev.sql.builder.DeleteSqlBuilder;
import cn.dinodev.sql.builder.InsertSqlBuilder;
import cn.dinodev.sql.builder.SelectSqlBuilder;
import cn.dinodev.sql.builder.UpdateSqlBuilder;
import cn.dinodev.sql.builder.WhereGroup;
import cn.dinodev.sql.dialect.Dialect;

/**
 * 实体仓库。所有数据访问都经过同一条路径：仓库生成<b>已施加作用域</b>的 SQL 构建器，再由仓库执行。
 * <p>
 * <b>作用域（自动、不可被 OR 绕过）</b>
 * <ul>
 *   <li>行级租户（{@code TenantRowEntity}）：读 / 改 / 删追加 {@code tenant_id = 当前租户}，插入时强制写入当前租户；</li>
 *   <li>表级 / schema 级租户：表名解析为当前租户的物理表；</li>
 *   <li>逻辑删除（{@code LogicalDelete}）：读 / 改追加 {@code status <> 'deleted'}，删除改为更新状态；
 *       {@link #withDeleted()} 可查询已删除数据，租户隔离不变；</li>
 *   <li>没有租户上下文时访问租户实体直接抛出 {@code MissingTenantException}；跨租户访问需在
 *       {@code DataScope.runAsSystem(reason, ...)} 中进行。</li>
 * </ul>
 * <b>执行约束</b>：{@code list/queryList/page/count/execute} 等只接受由仓库创建的构建器（{@link #select()}、
 * {@link #update()} 等）；自行 {@code XxxSqlBuilder.create(...)} 的构建器只能在系统作用域执行。
 * <p>
 * 简单查询可直接声明为派生查询方法（如 {@code List<Note> findByTitleAndLevel(String title, Level level)}），
 * 按返回类型选择查询列，见 {@link cn.dinodev.spring.data.repository.query.DerivedQuery}；复杂查询写成 default 方法。
 * 不支持 {@code @Query} 原生 SQL；方法名不合法时启动报错。
 *
 * @param <T> 实体类型
 * @param <K> 主键类型
 * @author Cody Lu
 * @since 2026-12-17
 */
public interface DinoRepository<T, K> {

  // ==================== 元数据 ====================

  /**
   * @return 实体类
   */
  Class<T> entityClass();

  /**
   * @return 主键类型
   */
  Class<K> keyClass();

  /**
   * @return 实体元数据
   */
  EntityMeta entityMeta();

  /**
   * 创建一个空的实体。
   *
   * @return 实体
   */
  default T newEntity() {
    return org.springframework.beans.BeanUtils.instantiateClass(entityClass());
  }

  /**
   * 实体按租户隔离时以指定租户执行，否则直接执行并忽略 {@code tenantId}（可为空）。
   *
   * @param <R> 返回类型
   * @param tenantId 租户ID
   * @param action 操作
   * @return 操作结果
   */
  default <R> R inTenant(final String tenantId, final java.util.function.Supplier<R> action) {
    return entityMeta().isTenantable() ? cn.dinodev.spring.data.scope.DataScope.runAsTenant(tenantId, action)
        : action.get();
  }

  /**
   * @return SQL 方言
   */
  Dialect dialect();

  /**
   * 当前作用域下的物理表名（已加引号，表级 / schema 级租户会解析为租户表）。
   *
   * @return 表名
   */
  String table();

  /**
   * 将属性名或列名解析为已加引号的列名；未知名称抛出 {@link IllegalArgumentException}。
   *
   * @param propertyOrColumn 属性名或列名
   * @return 列名
   */
  String column(String propertyOrColumn);

  // ==================== 已施加作用域的构建器 ====================

  /**
   * @return {@code SELECT * FROM table}，已施加作用域
   */
  SelectSqlBuilder select();

  /**
   * @param alias 表别名
   * @return {@code SELECT * FROM table AS alias}，已施加作用域（条件列带别名）
   */
  SelectSqlBuilder select(String alias);

  /**
   * 查询其他实体（施加该实体自己的作用域），常用于 JOIN 主表不同的查询。
   *
   * @param entityClass 实体类
   * @param alias 表别名，可为 null
   * @return 构建器
   */
  SelectSqlBuilder selectFrom(Class<?> entityClass, String alias);

  /**
   * @return {@code UPDATE table}，已施加作用域；没有普通条件时拒绝执行
   */
  UpdateSqlBuilder update();

  /**
   * 行级租户实体会预先 {@code set(tenant_id, 当前租户)}（系统作用域除外），再次设置租户列会抛出异常。
   *
   * @return {@code INSERT INTO table}
   */
  InsertSqlBuilder insert();

  /**
   * 物理删除（逻辑删除实体也会物理删除），只施加租户作用域；没有普通条件时拒绝执行。
   *
   * @return {@code DELETE FROM table}
   */
  DeleteSqlBuilder hardDelete();

  /**
   * 按条件删除：逻辑删除实体更新状态，否则物理删除。条件为空时拒绝执行。
   *
   * @param where 条件
   * @return 影响行数
   */
  int deleteWhere(Consumer<WhereGroup> where);

  /**
   * 包含已逻辑删除数据的视图（租户隔离仍然生效）。
   *
   * @return 仓库视图
   */
  DinoRepository<T, K> withDeleted();

  // ==================== 执行 ====================

  /**
   * @param sql 查询
   * @return 实体列表
   */
  List<T> list(SelectSqlBuilder sql);

  /**
   * 唯一结果：多于一条时抛 {@link org.springframework.dao.IncorrectResultSizeDataAccessException}。
   * 允许多条、只要第一条时用 {@link #findFirst(SelectSqlBuilder)}。
   *
   * @param sql 查询
   * @return 唯一结果
   */
  Optional<T> findOne(SelectSqlBuilder sql);

  /**
   * 同 {@link #findOne(SelectSqlBuilder)}，无结果时返回 null（与 {@link #getById} 一致的可空约定）。
   *
   * @param sql 查询
   * @return 唯一结果，无结果为 null
   */
  default T getOne(final SelectSqlBuilder sql) {
    return findOne(sql).orElse(null);
  }

  /**
   * 第一条结果（多于一条时取第一条，只从数据库读取一行；需要确定顺序时请加排序）。
   *
   * @param sql 查询
   * @return 第一条结果
   */
  Optional<T> findFirst(SelectSqlBuilder sql);

  /**
   * 同 {@link #findFirst(SelectSqlBuilder)}，无结果时返回 null。
   *
   * @param sql 查询
   * @return 第一条结果，无结果为 null
   */
  default T getFirst(final SelectSqlBuilder sql) {
    return findFirst(sql).orElse(null);
  }

  /**
   * @param <R> 结果类型
   * @param sql 查询
   * @param type 结果类型（简单类型取第一列；接口生成投影；其他类按列映射）
   * @return 结果列表
   */
  <R> List<R> queryList(SelectSqlBuilder sql, Class<R> type);

  /**
   * 唯一结果：多于一条时抛 {@link org.springframework.dao.IncorrectResultSizeDataAccessException}。
   *
   * @param <R> 结果类型
   * @param sql 查询
   * @param type 结果类型
   * @return 唯一结果
   */
  <R> Optional<R> queryOne(SelectSqlBuilder sql, Class<R> type);

  /**
   * 同 {@link #queryOne(SelectSqlBuilder, Class)}，无结果时返回 null。
   *
   * @param <R> 结果类型
   * @param sql 查询
   * @param type 结果类型
   * @return 唯一结果，无结果为 null
   */
  default <R> R getOne(final SelectSqlBuilder sql, final Class<R> type) {
    return queryOne(sql, type).orElse(null);
  }

  /**
   * 第一条结果（多于一条时取第一条，只从数据库读取一行）。
   *
   * @param <R> 结果类型
   * @param sql 查询
   * @param type 结果类型
   * @return 第一条结果
   */
  <R> Optional<R> queryFirst(SelectSqlBuilder sql, Class<R> type);

  /**
   * 同 {@link #queryFirst(SelectSqlBuilder, Class)}，无结果时返回 null。
   *
   * @param <R> 结果类型
   * @param sql 查询
   * @param type 结果类型
   * @return 第一条结果，无结果为 null
   */
  default <R> R getFirst(final SelectSqlBuilder sql, final Class<R> type) {
    return queryFirst(sql, type).orElse(null);
  }

  /**
   * 查询为 Map。
   *
   * @param <MK> key 类型
   * @param <MV> value 类型
   * @param sql 查询
   * @param keyColumn key 列标签
   * @param keyType key 类型
   * @param valueColumn value 列标签；为 null 时将整行映射为 valueType
   * @param valueType value 类型
   * @return Map
   */
  <MK, MV> Map<MK, MV> queryForMap(SelectSqlBuilder sql, String keyColumn, Class<MK> keyType, String valueColumn,
      Class<MV> valueType);

  /**
   * @param sql 查询（使用其 {@code buildCount()}）
   * @return 条数
   */
  long count(SelectSqlBuilder sql);

  /**
   * @param sql 查询
   * @return 是否存在
   */
  boolean exists(SelectSqlBuilder sql);

  /**
   * 分页查询；排序属性映射为列名并按标识符校验。
   *
   * @param sql 查询
   * @param page 分页
   * @return 分页结果
   */
  Page<T> page(SelectSqlBuilder sql, PageRequest page);

  /**
   * @param <R> 结果类型
   * @param sql 查询
   * @param page 分页
   * @param type 结果类型
   * @return 分页结果
   */
  <R> Page<R> page(SelectSqlBuilder sql, PageRequest page, Class<R> type);

  /**
   * 执行 INSERT / UPDATE / DELETE。
   *
   * @param sql 语句
   * @return 影响行数
   */
  int execute(SqlBuilder sql);

  // ==================== 原生 SQL（受限） ====================

  /**
   * 执行原生查询，仅用于构建器难以表达的 SQL（CTE、DISTINCT ON、LATERAL、jsonb 运算等）。
   * <ul>
   *   <li>参数一律使用命名占位符 {@code :name} 绑定，集合参数自动展开（{@code IN (:ids)}）；</li>
   *   <li>值为 {@link org.springframework.jdbc.core.SqlParameterValue} 时原样绑定，可用于指定 null 的 SQL 类型；
   *       参数可用 {@link NativeParams#of} 构造（允许 null），带类型的 null 用 {@link NativeParams#typed}；</li>
   *   <li>不追加逻辑删除条件，SQL 自行负责（如 {@code status = 'ok'}）；</li>
   *   <li>租户实体（行级 / 表级 / schema 级）只能在 {@code DataScope.runAsSystem(...)} 中执行，否则抛异常。</li>
   * </ul>
   *
   * @param <R> 结果类型：实体、接口 / DTO 投影或单列简单类型
   * @param sql 原生 SQL
   * @param params 命名参数，可为空
   * @param type 结果类型
   * @return 结果列表
   */
  <R> List<R> nativeQuery(String sql, Map<String, ?> params, Class<R> type);

  /**
   * 执行原生查询，使用自定义的行映射，规则同 {@link #nativeQuery(String, Map, Class)}。
   *
   * @param <R> 结果类型
   * @param sql 原生 SQL
   * @param params 命名参数，可为空
   * @param rowMapper 行映射
   * @return 结果列表
   */
  <R> List<R> nativeQuery(String sql, Map<String, ?> params, org.springframework.jdbc.core.RowMapper<R> rowMapper);

  /**
   * 执行原生查询并返回单个结果，规则同 {@link #nativeQuery(String, Map, Class)}。
   *
   * @param <R> 结果类型
   * @param sql 原生 SQL
   * @param params 命名参数，可为空
   * @param type 结果类型
   * @return 结果；没有记录时为空
   * @throws org.springframework.dao.IncorrectResultSizeDataAccessException 多于一条记录
   */
  <R> Optional<R> nativeQueryOne(String sql, Map<String, ?> params, Class<R> type);

  /**
   * 执行原生 INSERT / UPDATE / DELETE，规则同 {@link #nativeQuery(String, Map, Class)}。
   * 不会自动填充审计字段。
   *
   * @param sql 原生 SQL
   * @param params 命名参数，可为空
   * @return 影响行数
   */
  int nativeUpdate(String sql, Map<String, ?> params);

  // ==================== 实体操作 ====================

  /**
   * @param id 主键
   * @return 实体
   */
  Optional<T> findById(K id);

  /**
   * @param id 主键
   * @return 实体，不存在时为 null
   */
  default T getById(final K id) {
    return findById(id).orElse(null);
  }

  /**
   * @param ids 主键
   * @return 实体列表
   */
  List<T> findAllById(Collection<K> ids);

  /**
   * @param id 主键
   * @return 是否存在
   */
  boolean existsById(K id);

  /**
   * @return 当前作用域内的全部实体
   */
  List<T> findAll();

  /**
   * @param page 分页
   * @return 分页结果
   */
  Page<T> findAll(PageRequest page);

  /**
   * @return 当前作用域内的条数
   */
  long count();

  /**
   * 插入实体；自动填充审计字段与租户，数据库生成的主键回写到实体。
   *
   * @param entity 实体
   * @return 实体本身
   */
  T insert(T entity);

  /**
   * @param entities 实体
   * @return 实体列表
   */
  List<T> insertAll(Collection<T> entities);

  /**
   * 按主键更新所有可更新列（不含主键、租户列与 {@code updatable = false} 的列）；乐观锁实体校验版本，冲突时抛出
   * {@code OptimisticLockingFailureException}。
   *
   * @param entity 实体
   * @return 是否更新成功
   */
  boolean update(T entity);

  /**
   * 按主键更新指定列；key 可以是属性名或列名，只允许可更新的列。
   *
   * @param id 主键
   * @param values 新值
   * @return 是否更新成功
   */
  boolean updateById(K id, Map<String, ?> values);

  /**
   * @param id 主键
   * @param column 属性名或列名
   * @param value 新值
   * @return 是否更新成功
   */
  default boolean updateById(final K id, final String column, final Object value) {
    final Map<String, Object> values = new java.util.LinkedHashMap<>();
    values.put(column, value);
    return updateById(id, values);
  }

  /**
   * 带版本校验的更新：{@code WHERE version = ?}，并递增版本。
   *
   * @param id 主键
   * @param values 新值
   * @param version 期望的当前版本
   * @return 是否更新成功（版本不匹配时为 false）
   */
  boolean updateByIdWithVersion(K id, Map<String, ?> values, Number version);

  /**
   * @param ids 主键
   * @param status 状态
   * @return 影响行数
   */
  int updateStatusByIds(Collection<K> ids, String status);

  /**
   * @param id 主键
   * @param status 状态
   * @return 是否更新成功
   */
  boolean updateStatusById(K id, String status);

  /**
   * 删除（逻辑删除实体更新状态）。
   *
   * @param id 主键
   * @return 是否删除成功
   */
  boolean deleteById(K id);

  /**
   * @param ids 主键
   * @return 影响行数
   */
  int deleteAllById(Collection<K> ids);
}
