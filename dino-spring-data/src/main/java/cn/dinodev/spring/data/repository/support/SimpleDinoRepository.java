// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.io.Serializable;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.JdbcUtils;

import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.page.Sort;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.meta.ColumnMeta;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.TenantNaming;
import cn.dinodev.sql.Oper;
import cn.dinodev.sql.SqlBuilder;
import cn.dinodev.sql.SqlFragment;
import cn.dinodev.sql.builder.DeleteSqlBuilder;
import cn.dinodev.sql.builder.InsertSqlBuilder;
import cn.dinodev.sql.builder.SelectSqlBuilder;
import cn.dinodev.sql.builder.UpdateSqlBuilder;
import cn.dinodev.sql.builder.WhereClause;
import cn.dinodev.sql.builder.WhereGroup;
import cn.dinodev.sql.dialect.Dialect;
import lombok.extern.slf4j.Slf4j;

/**
 * {@link DinoRepository} 的默认实现。
 *
 * @param <T> 实体类型
 * @param <K> 主键类型
 * @author Cody Lu
 * @since 2026-12-17
 */
@Slf4j
public class SimpleDinoRepository<T, K> implements DinoRepository<T, K> {

  private final Class<T> entityType;
  private final Class<K> keyType;
  private final EntityMeta meta;
  private final RepositoryContext ctx;
  private final boolean includeDeleted;
  private final Map<String, String> quotedColumns = new java.util.concurrent.ConcurrentHashMap<>();
  /** 不随租户变化的表名（非租户 / 行级租户），表级与 schema 级租户为 null。 */
  private final String staticTable;
  /** 原生 SQL 使用，首次调用时创建（构建期可能尚无 JdbcTemplate）。 */
  private volatile NamedParameterJdbcTemplate namedJdbcTemplate;

  /**
   * @param entityClass 实体类
   * @param keyClass 主键类型
   * @param ctx 基础设施
   */
  public SimpleDinoRepository(final Class<T> entityClass, final Class<K> keyClass, final RepositoryContext ctx) {
    this(entityClass, keyClass, ctx, false);
  }

  private SimpleDinoRepository(final Class<T> entityClass, final Class<K> keyClass, final RepositoryContext ctx,
      final boolean includeDeleted) {
    this.entityType = Objects.requireNonNull(entityClass, "entityClass");
    this.keyType = keyClass;
    this.ctx = Objects.requireNonNull(ctx, "ctx");
    this.meta = EntityMeta.of(entityType);
    this.includeDeleted = includeDeleted;
    final var level = meta.getTenantLevel();
    this.staticTable = level == cn.dinodev.spring.data.domain.TenantLevel.TABLE
        || level == cn.dinodev.spring.data.domain.TenantLevel.SCHEMA ? null
            : ctx.dialect().quoteIdentifier(meta.getTableName());
  }

  // ==================== 元数据 ====================

  @Override
  public Class<T> entityClass() {
    return entityType;
  }

  @Override
  public Class<K> keyClass() {
    return keyType;
  }

  @Override
  public EntityMeta entityMeta() {
    return meta;
  }

  @Override
  public Dialect dialect() {
    return ctx.dialect();
  }

  @Override
  public String table() {
    if (staticTable != null) {
      return staticTable;
    }
    final String base = meta.getTableName();
    return switch (meta.getTenantLevel()) {
      case TABLE -> quote(ctx.tenantNaming().tableName(base, safeTenantId()));
      case SCHEMA -> quote(ctx.tenantNaming().schemaName(safeTenantId())) + "." + quote(base);
      default -> quote(base);
    };
  }

  private String safeTenantId() {
    return TenantNaming.requireSafe(DataScope.requireTenantId(entityType.getSimpleName()));
  }

  @Override
  public String column(final String propertyOrColumn) {
    final String cached = quotedColumns.get(propertyOrColumn);
    if (cached != null) {
      return cached;
    }
    final ColumnMeta column = meta.findColumn(propertyOrColumn).orElseThrow(
        () -> new IllegalArgumentException("Unknown property/column " + propertyOrColumn + " of " + entityType.getName()));
    final String quoted = quote(column.column());
    // 只缓存精确的属性名 / 列名；大小写变体可能来自外部输入，不缓存以免无限增长
    if (propertyOrColumn.equals(column.property()) || propertyOrColumn.equals(column.column())) {
      quotedColumns.put(propertyOrColumn, quoted);
    }
    return quoted;
  }

  private String quote(final String column) {
    return ctx.dialect().quoteIdentifier(column);
  }

  private String ref(final String alias, final String column) {
    return alias == null ? quote(column) : alias + "." + quote(column);
  }

  // ==================== 作用域 ====================

  private boolean rowTenantFiltered() {
    return meta.getTenantLevel() == cn.dinodev.spring.data.domain.TenantLevel.ROW && !DataScope.isSystem();
  }

  private void applyTenantScope(final WhereClause<?> where, final String alias) {
    if (rowTenantFiltered()) {
      where.scopeEq(ref(alias, EntityMeta.TENANT_COLUMN), DataScope.requireTenantId(entityType.getSimpleName()));
    }
  }

  private void applyDeleteScope(final WhereClause<?> where, final String alias) {
    if (meta.isLogicalDelete() && !includeDeleted) {
      where.scope(ref(alias, EntityMeta.STATUS_COLUMN), Oper.NE, EntityMeta.STATUS_DELETED);
    }
  }

  // ==================== 构建器 ====================

  @Override
  public SelectSqlBuilder select() {
    return select(null);
  }

  @Override
  public SelectSqlBuilder select(final String alias) {
    final SelectSqlBuilder sql = alias == null ? SelectSqlBuilder.create(ctx.dialect(), table())
        : SelectSqlBuilder.create(ctx.dialect(), table(), alias);
    applyTenantScope(sql, alias);
    applyDeleteScope(sql, alias);
    return ScopedBuilders.issue(sql, meta);
  }

  @Override
  public SelectSqlBuilder selectFrom(final Class<?> otherEntity, final String alias) {
    if (otherEntity == entityType) {
      return select(alias);
    }
    final SimpleDinoRepository<?, ?> other = ctx.repositoryFor(otherEntity);
    return (includeDeleted ? other.withDeleted() : other).select(alias);
  }

  @Override
  public UpdateSqlBuilder update() {
    final UpdateSqlBuilder sql = UpdateSqlBuilder.create(ctx.dialect(), table());
    applyTenantScope(sql, null);
    applyDeleteScope(sql, null);
    return ScopedBuilders.issue(sql, meta);
  }

  @Override
  public InsertSqlBuilder insert() {
    final InsertSqlBuilder sql = InsertSqlBuilder.create(ctx.dialect(), table());
    if (rowTenantFiltered()) {
      sql.set(quote(EntityMeta.TENANT_COLUMN), DataScope.requireTenantId(entityType.getSimpleName()));
    }
    return ScopedBuilders.issue(sql, meta);
  }

  @Override
  public DeleteSqlBuilder hardDelete() {
    final DeleteSqlBuilder sql = DeleteSqlBuilder.create(ctx.dialect(), table());
    applyTenantScope(sql, null);
    return ScopedBuilders.issue(sql, meta);
  }

  @Override
  public int deleteWhere(final Consumer<WhereGroup> where) {
    if (meta.isLogicalDelete()) {
      return execute(markDeleted(update()).allOf(where));
    }
    return execute(hardDelete().allOf(where));
  }

  private UpdateSqlBuilder markDeleted(final UpdateSqlBuilder sql) {
    sql.set(quote(EntityMeta.STATUS_COLUMN), EntityMeta.STATUS_DELETED);
    meta.findColumn(EntityBase.Fields.updateAt).ifPresent(col -> sql.set(quote(col.column()), new Date()));
    return sql;
  }

  @Override
  public DinoRepository<T, K> withDeleted() {
    return includeDeleted ? this : new SimpleDinoRepository<>(entityType, keyType, ctx, true);
  }

  // ==================== 执行 ====================

  private Object[] params(final SqlFragment fragment) {
    final List<Object> params = fragment.params();
    final Object[] out = new Object[params.size()];
    for (int i = 0; i < out.length; i++) {
      out[i] = ctx.codec().toDbParameter(params.get(i));
    }
    return out;
  }

  /** 仓库以实体基类声明时，调用方只知道基类；读取为实际实体。 */
  @SuppressWarnings("unchecked")
  private <R> Class<R> resultType(final Class<R> type) {
    final boolean entityBase = !type.isInterface() && java.lang.reflect.Modifier.isAbstract(type.getModifiers())
        && type.isAssignableFrom(entityType);
    return entityBase ? (Class<R>) entityType : type;
  }

  private SqlFragment build(final SqlBuilder sql) {
    ScopedBuilders.requireScoped(sql);
    final SqlFragment fragment = sql.build();
    ScopedBuilders.requireScopedTables(sql, fragment, ctx.tenantNaming());
    if (log.isDebugEnabled()) {
      log.debug("SQL: {}\nPARAMS: {}", fragment.sql(), fragment.params());
    }
    return fragment;
  }

  @Override
  public List<T> list(final SelectSqlBuilder sql) {
    return queryList(sql, entityType);
  }

  @Override
  public Optional<T> findOne(final SelectSqlBuilder sql) {
    return queryOne(sql, entityType);
  }

  @Override
  public <R> List<R> queryList(final SelectSqlBuilder sql, final Class<R> type) {
    final SqlFragment fragment = build(sql);
    return ctx.jdbc().query(fragment.sql(), ctx.rowMappers().forType(resultType(type)), params(fragment));
  }

  @Override
  public Optional<T> findFirst(final SelectSqlBuilder sql) {
    return queryFirst(sql, entityType);
  }

  @Override
  public <R> Optional<R> queryOne(final SelectSqlBuilder sql, final Class<R> type) {
    final List<R> list = queryAtMost(sql, type, 2);
    if (list.size() > 1) {
      throw new IncorrectResultSizeDataAccessException(1);
    }
    return list.isEmpty() ? Optional.empty() : Optional.ofNullable(list.get(0));
  }

  @Override
  public <R> Optional<R> queryFirst(final SelectSqlBuilder sql, final Class<R> type) {
    final List<R> list = queryAtMost(sql, type, 1);
    return list.isEmpty() ? Optional.empty() : Optional.ofNullable(list.get(0));
  }

  private <R> List<R> queryAtMost(final SelectSqlBuilder sql, final Class<R> type, final int maxRows) {
    final SqlFragment fragment = build(sql);
    final Object[] args = params(fragment);
    // maxRows 由驱动 / 数据库截断，不改写 SQL，也不修改调用方的构建器
    return ctx.jdbc().query(con -> {
      final PreparedStatement ps = con.prepareStatement(fragment.sql());
      ps.setMaxRows(maxRows);
      bind(ps, args);
      return ps;
    }, ctx.rowMappers().forType(resultType(type)));
  }

  @Override
  public <MK, MV> Map<MK, MV> queryForMap(final SelectSqlBuilder sql, final String keyColumn, final Class<MK> keyType,
      final String valueColumn, final Class<MV> valueType) {
    final SqlFragment fragment = build(sql);
    final RowMapper<MV> valueMapper = valueColumn == null ? ctx.rowMappers().forType(valueType) : null;
    final Map<MK, MV> result = new HashMap<>();
    ctx.jdbc().query(fragment.sql(), rs -> {
      final MK key = ctx.codec().convert(JdbcUtils.getResultSetValue(rs, rs.findColumn(keyColumn)), keyType);
      final MV value = valueMapper != null ? valueMapper.mapRow(rs, rs.getRow())
          : ctx.codec().convert(JdbcUtils.getResultSetValue(rs, rs.findColumn(valueColumn)), valueType);
      result.put(key, value);
    }, params(fragment));
    return result;
  }

  @Override
  public long count(final SelectSqlBuilder sql) {
    ScopedBuilders.requireScoped(sql);
    final SqlFragment fragment = sql.buildCount();
    ScopedBuilders.requireScopedTables(sql, fragment, ctx.tenantNaming());
    final Long count = ctx.jdbc().queryForObject(fragment.sql(), Long.class, params(fragment));
    return count == null ? 0 : count;
  }

  @Override
  public boolean exists(final SelectSqlBuilder sql) {
    return count(sql) > 0;
  }

  @Override
  public Page<T> page(final SelectSqlBuilder sql, final PageRequest page) {
    return page(sql, page, entityType);
  }

  @Override
  public <R> Page<R> page(final SelectSqlBuilder sql, final PageRequest page, final Class<R> type) {
    Objects.requireNonNull(page, "page");
    for (Sort.Order order : page.getSort().getOrders()) {
      sql.orderBy(sortColumn(order.property()), order.ascending());
    }
    sql.limit(page.getPageSize(), page.getOffset());
    final List<R> content = queryList(sql, type);
    // 当前页不满且（第一页或有数据）时可直接得出总数，省去一次 count（count 会忽略 ORDER BY / LIMIT）
    final boolean lastPage = content.size() < page.getPageSize() && (page.getOffset() == 0 || !content.isEmpty());
    final long total = lastPage ? page.getOffset() + content.size() : count(sql);
    return Page.of(content, page, total);
  }

  /**
   * 将排序属性映射为列名：{@code alias.prop} 映射为 {@code alias."column"}，未知属性原样返回（仍由构建器按标识符校验）。
   */
  private String sortColumn(final String property) {
    final int dot = property.lastIndexOf('.');
    final String prefix = dot < 0 ? null : property.substring(0, dot);
    final String name = property.substring(dot + 1);
    return meta.findColumn(name).map(c -> ref(prefix, c.column())).orElse(property);
  }

  @Override
  public int execute(final SqlBuilder sql) {
    final SqlFragment fragment = build(sql);
    return ctx.jdbc().update(fragment.sql(), params(fragment));
  }

  // ==================== 原生 SQL（受限） ====================

  @Override
  public <R> List<R> nativeQuery(final String sql, final Map<String, ?> params, final Class<R> type) {
    final MapSqlParameterSource source = nativeParams(sql, params);
    return namedJdbc().query(sql, source, ctx.rowMappers().forEntity(resultType(type)));
  }

  @Override
  public <R> List<R> nativeQuery(final String sql, final Map<String, ?> params, final RowMapper<R> rowMapper) {
    final MapSqlParameterSource source = nativeParams(sql, params);
    return namedJdbc().query(sql, source, Objects.requireNonNull(rowMapper, "rowMapper"));
  }

  @Override
  public <R> Optional<R> nativeQueryOne(final String sql, final Map<String, ?> params, final Class<R> type) {
    final List<R> list = nativeQuery(sql, params, type);
    if (list.size() > 1) {
      throw new IncorrectResultSizeDataAccessException(1, list.size());
    }
    return list.isEmpty() ? Optional.empty() : Optional.ofNullable(list.get(0));
  }

  @Override
  public int nativeUpdate(final String sql, final Map<String, ?> params) {
    return namedJdbc().update(sql, nativeParams(sql, params));
  }

  private NamedParameterJdbcTemplate namedJdbc() {
    NamedParameterJdbcTemplate named = namedJdbcTemplate;
    if (named == null) {
      named = new NamedParameterJdbcTemplate(ctx.jdbc());
      namedJdbcTemplate = named;
    }
    return named;
  }

  private MapSqlParameterSource nativeParams(final String sql, final Map<String, ?> params) {
    if (!DataScope.isSystem()) {
      if (meta.getTenantLevel() != cn.dinodev.spring.data.domain.TenantLevel.NOT) {
        throw new IllegalStateException("Native SQL on tenant entity " + entityType.getName()
            + " bypasses tenant isolation; run it inside DataScope.runAsSystem(...)");
      }
      final String tenantTable = cn.dinodev.spring.data.scope.NativeSqlTenantGuard.findTenantTable(sql);
      if (tenantTable != null) {
        throw new IllegalStateException("Native SQL references tenant table " + tenantTable
            + " and bypasses tenant isolation; run it inside DataScope.runAsSystem(...)");
      }
    }
    if (log.isDebugEnabled()) {
      log.debug("NATIVE SQL: {}\nPARAMS: {}", sql, params);
    }
    final MapSqlParameterSource source = new MapSqlParameterSource();
    if (params != null) {
      params.forEach((name, value) -> source.addValue(name, nativeValue(value)));
    }
    return source;
  }

  private Object nativeValue(final Object value) {
    // 调用方显式指定了 SQL 类型（如带类型的 null），原样交给 JDBC
    if (value instanceof SqlParameterValue) {
      return value;
    }
    if (value instanceof Collection<?> values) {
      return values.stream().map(ctx.codec()::toDbParameter).toList();
    }
    return ctx.codec().toDbParameter(value);
  }

  // ==================== 实体操作 ====================

  private String idRef() {
    return quote(meta.requireIdColumn().column());
  }

  @Override
  public Optional<T> findById(final K id) {
    org.springframework.util.Assert.notNull(id, "id must not be null");
    final SqlFragment fragment = build(select().eq(idRef(), id));
    return Optional.ofNullable(org.springframework.dao.support.DataAccessUtils.singleResult(
        ctx.jdbc().query(fragment.sql(), ctx.rowMappers().forEntity(entityType), params(fragment))));
  }

  @Override
  public List<T> findAllById(final Collection<K> ids) {
    if (ids == null || ids.isEmpty()) {
      return List.of();
    }
    return list(select().in(idRef(), ids));
  }

  @Override
  public boolean existsById(final K id) {
    org.springframework.util.Assert.notNull(id, "id must not be null");
    return exists(select().eq(idRef(), id));
  }

  @Override
  public List<T> findAll() {
    return list(select());
  }

  @Override
  public Page<T> findAll(final PageRequest page) {
    return page(select(), page);
  }

  @Override
  public long count() {
    return count(select());
  }

  @Override
  public T insert(final T entity) {
    Objects.requireNonNull(entity, "entity");
    prepareInsert(entity);
    final SqlFragment fragment = insertFragment(entity);
    if (!needsGeneratedKey(entity)) {
      ctx.jdbc().update(fragment.sql(), params(fragment));
      return entity;
    }
    final GeneratedKeyHolder keys = new GeneratedKeyHolder();
    final Object[] args = params(fragment);
    ctx.jdbc().update(con -> {
      final PreparedStatement ps = con.prepareStatement(fragment.sql(), new String[] { meta.getIdColumn().column() });
      bind(ps, args);
      return ps;
    }, keys);
    assignKeys(List.of(entity), keys);
    return entity;
  }

  private SqlFragment insertFragment(final T entity) {
    final InsertSqlBuilder sql = ScopedBuilders.issue(InsertSqlBuilder.create(ctx.dialect(), table()), meta);
    for (ColumnMeta c : meta.getColumns()) {
      final Object value = c.get(entity);
      if (!c.insertable()) {
        continue;
      }
      if (value != null) {
        sql.set(quote(c.column()), ctx.codec().toDb(c, value));
      } else if (ctx.insertNullColumns() && !c.equals(meta.getIdColumn())) {
        sql.set(quote(c.column()), null);
      }
    }
    return build(sql);
  }

  private boolean needsGeneratedKey(final T entity) {
    final ColumnMeta id = meta.getIdColumn();
    return id != null && id.get(entity) == null;
  }

  private static void bind(final PreparedStatement ps, final Object[] args) throws java.sql.SQLException {
    for (int i = 0; i < args.length; i++) {
      org.springframework.jdbc.core.StatementCreatorUtils.setParameterValue(ps, i + 1,
          org.springframework.jdbc.core.SqlTypeValue.TYPE_UNKNOWN, args[i]);
    }
  }

  private void assignKeys(final List<T> entities, final GeneratedKeyHolder keys) {
    final ColumnMeta id = meta.getIdColumn();
    final List<Map<String, Object>> keyList = keys.getKeyList();
    for (int i = 0; i < entities.size() && i < keyList.size(); i++) {
      final Map<String, Object> row = keyList.get(i);
      final Object generated = row.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(id.column()))
          .map(Map.Entry::getValue).findFirst().orElseGet(() -> row.values().iterator().next());
      id.set(entities.get(i), ctx.codec().convert(generated, id.javaType()));
    }
  }

  /**
   * 批量插入：按非空列组合分组（同组 SQL 相同，空列仍由数据库默认值处理），每组一次 JDBC 批处理，自增主键批量回写。
   */
  @Override
  public List<T> insertAll(final Collection<T> entities) {
    final Map<String, List<T>> groups = new java.util.LinkedHashMap<>();
    final Map<String, SqlFragment> templates = new HashMap<>();
    final Map<T, Object[]> args = new java.util.IdentityHashMap<>();
    for (T entity : entities) {
      Objects.requireNonNull(entity, "entity");
      prepareInsert(entity);
      final SqlFragment fragment = insertFragment(entity);
      final String key = needsGeneratedKey(entity) + "|" + fragment.sql();
      templates.putIfAbsent(key, fragment);
      groups.computeIfAbsent(key, k -> new ArrayList<>()).add(entity);
      args.put(entity, params(fragment));
    }
    for (Map.Entry<String, List<T>> group : groups.entrySet()) {
      insertGroup(templates.get(group.getKey()).sql(), group.getValue(), args, group.getKey().startsWith("true"));
    }
    return new ArrayList<>(entities);
  }

  private void insertGroup(final String sql, final List<T> rows, final Map<T, Object[]> args,
      final boolean generated) {
    final org.springframework.jdbc.core.BatchPreparedStatementSetter setter =
        new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
          @Override
          public void setValues(final PreparedStatement ps, final int index) throws java.sql.SQLException {
            bind(ps, args.get(rows.get(index)));
          }

          @Override
          public int getBatchSize() {
            return rows.size();
          }
        };
    if (!generated) {
      ctx.jdbc().batchUpdate(sql, setter);
      return;
    }
    final GeneratedKeyHolder keys = new GeneratedKeyHolder();
    ctx.jdbc().batchUpdate(con -> con.prepareStatement(sql, new String[] { meta.getIdColumn().column() }), setter,
        keys);
    assignKeys(rows, keys);
  }

  private void prepareInsert(final T entity) {
    if (meta.isUuidGenerated()) {
      assignUuid(entity);
    } else if (meta.isIdGenerated() && "".equals(meta.getIdColumn().get(entity))) {
      // 数据库生成的主键：空字符串视为未指定，省略该列以使用数据库默认值
      meta.getIdColumn().set(entity, null);
    }
    if (entity instanceof EntityBase<?> base) {
      final Date now = new Date();
      if (base.getCreateAt() == null) {
        base.setCreateAt(now);
      }
      if (base.getUpdateAt() == null) {
        base.setUpdateAt(now);
      }
      if (base.getStatus() == null) {
        base.setStatus("ok");
      }
      if (isBlank(base.getCreateBy())) {
        base.setCreateBy(currentUserRef());
      }
    }
    initVersion(entity);
    if (meta.getTenantLevel() == cn.dinodev.spring.data.domain.TenantLevel.ROW) {
      assignTenant(entity);
    }
  }

  /** Versioned 实体的版本为空时置 0：省略该列会写入数据库默认值而实体中仍为 null，后续 update 必然冲突。 */
  private void initVersion(final T entity) {
    if (meta.isVersioned()) {
      meta.findColumn(EntityMeta.VERSION_COLUMN).filter(version -> version.get(entity) == null)
          .ifPresent(version -> version.set(entity, ctx.codec().convert(0L, version.javaType())));
    }
  }

  /** {@code @GeneratedValue} 的 String / UUID 主键为空时生成。 */
  private void assignUuid(final T entity) {
    final ColumnMeta id = meta.getIdColumn();
    final Object current = id.get(entity);
    if (current == null || current instanceof String text && text.isEmpty()) {
      final java.util.UUID uuid = ctx.idGenerator().uuid();
      id.set(entity, id.javaType() == String.class ? uuid.toString() : uuid);
    }
  }

  private void assignTenant(final T entity) {
    final ColumnMeta tenant = meta.findColumn(EntityMeta.TENANT_COLUMN).orElseThrow();
    final Object assigned = tenant.get(entity);
    if (DataScope.isSystem()) {
      // 系统作用域保留实体自带的租户（可为 null，表示平台级数据）
      return;
    }
    final String current = DataScope.requireTenantId(entityType.getSimpleName());
    if (assigned == null) {
      tenant.set(entity, current);
    } else if (!current.equals(assigned)) {
      throw new IllegalStateException("Entity tenant " + assigned + " does not match current tenant " + current);
    }
  }

  private static String currentUserRef() {
    if (ContextHelper.getDinoContext() == null) {
      return null;
    }
    final User<Serializable> user = ContextHelper.currentUser();
    if (user == null) {
      return null;
    }
    return user.getUserType() == null ? String.valueOf(user.getId())
        : user.getId() + ":" + user.getUserType().getType();
  }

  private static boolean isBlank(final String text) {
    return text == null || text.isBlank();
  }

  @Override
  public boolean update(final T entity) {
    Objects.requireNonNull(entity, "entity");
    final Object idValue = Objects.requireNonNull(meta.requireIdColumn().get(entity), "entity id");
    touch(entity);
    final ColumnMeta version = meta.isVersioned() ? meta.findColumn(EntityMeta.VERSION_COLUMN).orElse(null) : null;
    final UpdateSqlBuilder sql = update();
    for (ColumnMeta c : meta.getColumns()) {
      if (c.updatable() && !c.equals(version) && !EntityMeta.TENANT_COLUMN.equalsIgnoreCase(c.column())) {
        sql.set(quote(c.column()), ctx.codec().toDb(c, c.get(entity)));
      }
    }
    sql.eq(idRef(), idValue);
    if (version == null) {
      return execute(sql) == 1;
    }
    final Number current = (Number) version.get(entity);
    final String versionRef = quote(version.column());
    sql.setRaw(versionRef, "COALESCE(" + versionRef + ", 0) + 1");
    whereVersion(sql, versionRef, current);
    if (execute(sql) != 1) {
      throw new OptimisticLockingFailureException("Optimistic lock conflict: " + entityType.getSimpleName()
          + " id=" + idValue + " version=" + current);
    }
    version.set(entity, ctx.codec().convert(current == null ? 1L : current.longValue() + 1, version.javaType()));
    return true;
  }

  private static void touch(final Object entity) {
    if (entity instanceof EntityBase<?> base) {
      base.setUpdateAt(new Date());
      final String user = currentUserRef();
      if (user != null) {
        base.setUpdateBy(user);
      }
    }
  }

  @Override
  public boolean updateById(final K id, final Map<String, ?> values) {
    return execute(updateByIdSql(id, values)) == 1;
  }

  @Override
  public boolean updateByIdWithVersion(final K id, final Map<String, ?> values, final Number version) {
    if (!meta.isVersioned()) {
      throw new IllegalStateException(entityType.getName() + " does not implement Versioned");
    }
    final String versionRef = column(EntityMeta.VERSION_COLUMN);
    final UpdateSqlBuilder sql = updateByIdSql(id, values);
    sql.setRaw(versionRef, "COALESCE(" + versionRef + ", 0) + 1");
    whereVersion(sql, versionRef, version);
    return execute(sql) == 1;
  }

  /** 历史数据的版本可能为 NULL，视为 0（读取实体时也可能已填充为字段默认值 0）。 */
  private static void whereVersion(final UpdateSqlBuilder sql, final String versionRef, final Number expected) {
    sql.whereRaw("COALESCE(" + versionRef + ", 0) = ?", expected == null ? 0L : expected);
  }

  private UpdateSqlBuilder updateByIdSql(final K id, final Map<String, ?> values) {
    org.springframework.util.Assert.notNull(id, "id must not be null");
    if (values == null || values.isEmpty()) {
      throw new IllegalArgumentException("values cannot be empty");
    }
    final UpdateSqlBuilder sql = update();
    final ColumnMeta updateAt = meta.findColumn(EntityBase.Fields.updateAt).filter(ColumnMeta::updatable).orElse(null);
    boolean touched = false;
    for (Map.Entry<String, ?> entry : values.entrySet()) {
      final ColumnMeta column = meta.findColumn(entry.getKey()).orElseThrow(() -> new IllegalArgumentException(
          "Unknown property/column " + entry.getKey() + " of " + entityType.getName()));
      if (!column.updatable() || EntityMeta.TENANT_COLUMN.equalsIgnoreCase(column.column())
          || EntityMeta.VERSION_COLUMN.equalsIgnoreCase(column.column()) && meta.isVersioned()) {
        throw new IllegalArgumentException("Column " + column.column() + " of " + entityType.getName()
            + " is not updatable");
      }
      sql.set(quote(column.column()), ctx.codec().toDb(column, entry.getValue()));
      touched |= column.equals(updateAt);
    }
    if (updateAt != null && !touched) {
      sql.set(quote(updateAt.column()), new Date());
    }
    return sql.eq(idRef(), id);
  }

  @Override
  public int updateStatusByIds(final Collection<K> ids, final String status) {
    if (ids == null || ids.isEmpty()) {
      return 0;
    }
    final UpdateSqlBuilder sql = update().set(column(EntityMeta.STATUS_COLUMN), status).in(idRef(), ids);
    return execute(sql);
  }

  @Override
  public boolean updateStatusById(final K id, final String status) {
    org.springframework.util.Assert.notNull(id, "id must not be null");
    return execute(update().set(column(EntityMeta.STATUS_COLUMN), status).eq(idRef(), id)) == 1;
  }

  @Override
  public boolean deleteById(final K id) {
    org.springframework.util.Assert.notNull(id, "id must not be null");
    return deleteWhere(w -> w.eq(idRef(), id)) == 1;
  }

  @Override
  public int deleteAllById(final Collection<K> ids) {
    if (ids == null || ids.isEmpty()) {
      return 0;
    }
    return deleteWhere(w -> w.in(idRef(), ids));
  }

  @Override
  public String toString() {
    return "DinoRepository[" + entityType.getSimpleName() + (includeDeleted ? ", withDeleted" : "") + "]";
  }
}
