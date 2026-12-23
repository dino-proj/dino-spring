// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.meta;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.BeanUtils;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;

import cn.dinodev.spring.commons.utils.NamingUtils;
import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.domain.LogicalDelete;
import cn.dinodev.spring.data.domain.TenantLevel;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import cn.dinodev.spring.data.domain.TenantSchemaEntity;
import cn.dinodev.spring.data.domain.TenantTableEntity;
import cn.dinodev.spring.data.domain.Versioned;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 实体（或任意结果 Bean）的映射元数据，基于 jakarta.persistence 注解解析并缓存：
 * <ul>
 *   <li>表名：{@code @Table(name)}，否则为类名的下划线形式；</li>
 *   <li>列：所有有 getter/setter 的非 static、非 transient、非 {@code @Transient} 字段；列名取 {@code @Column(name)}，
 *       否则为属性名的下划线形式；{@code insertable/updatable} 取自 {@code @Column}；</li>
 *   <li>主键：{@code @Id} 字段；JSON 列：{@code columnDefinition} 含 json，或属性不是简单类型；</li>
 *   <li>租户级别由 {@link TenantRowEntity} / {@link TenantTableEntity} / {@link TenantSchemaEntity} 决定，
 *       逻辑删除由 {@link LogicalDelete}、乐观锁由 {@link Versioned} 决定。</li>
 * </ul>
 *
 * @author Cody Lu
 */
public final class EntityMeta {

  /** 租户列名。 */
  public static final String TENANT_COLUMN = "tenant_id";

  /** 状态列名（逻辑删除使用）。 */
  public static final String STATUS_COLUMN = "status";

  /** 逻辑删除后的状态值。 */
  public static final String STATUS_DELETED = "deleted";

  /** 版本列名。 */
  public static final String VERSION_COLUMN = "version";

  private static final Map<Class<?>, EntityMeta> CACHE = new ConcurrentHashMap<>();

  /** 内置简单类型判断的缓存（不含可注册的转换类型，后者由 {@link ConvertibleTypes} 缓存）。 */
  private static final Map<Class<?>, Boolean> BUILTIN_SIMPLE = new ConcurrentHashMap<>();

  private final Class<?> domainClass;
  private final String tableName;
  private final TenantLevel tenantLevel;
  private final boolean logicalDelete;
  private final boolean versioned;
  private final List<ColumnMeta> columns;
  private final Map<String, ColumnMeta> byProperty;
  private final Map<String, ColumnMeta> byColumn;
  private final ColumnMeta idColumn;
  private final boolean uuidGenerated;
  private final boolean idGenerated;

  private EntityMeta(final Class<?> domainClass) {
    this.domainClass = domainClass;
    final Table table = AnnotatedElementUtils.findMergedAnnotation(domainClass, Table.class);
    this.tableName = table != null && !table.name().isBlank() ? table.name()
        : NamingUtils.toSnake(domainClass.getSimpleName());
    this.tenantLevel = resolveTenantLevel(domainClass);
    // 没有 @Table 的非租户类可能只是结果类型，类名推导出的表名不可信
    if (table != null || tenantLevel != TenantLevel.NOT) {
      cn.dinodev.spring.data.scope.NativeSqlTenantGuard.register(tableName, tenantLevel);
    }
    this.versioned = Versioned.class.isAssignableFrom(domainClass);
    this.logicalDelete = LogicalDelete.class.isAssignableFrom(domainClass);
    if (logicalDelete && !EntityBase.class.isAssignableFrom(domainClass)) {
      throw new IllegalStateException(domainClass.getName() + " implements LogicalDelete but does not extend "
          + EntityBase.class.getName());
    }
    this.columns = Collections.unmodifiableList(resolveColumns(domainClass).stream()
        .map(c -> tenantLevel == TenantLevel.ROW && TENANT_COLUMN.equals(c.column()) ? c.readOnly() : c).toList());
    final Map<String, ColumnMeta> props = new LinkedHashMap<>();
    final Map<String, ColumnMeta> cols = new LinkedHashMap<>();
    ColumnMeta id = null;
    for (ColumnMeta c : columns) {
      props.put(c.property(), c);
      cols.put(c.column().toLowerCase(Locale.ROOT), c);
      if (c.id()) {
        id = c;
      }
    }
    this.byProperty = Collections.unmodifiableMap(props);
    this.byColumn = Collections.unmodifiableMap(cols);
    this.idColumn = id;
    this.uuidGenerated = id != null && isUuidGenerated(domainClass, id);
    this.idGenerated = id != null && generatedValue(domainClass, id) != null;
    if (tenantLevel == TenantLevel.ROW && !cols.containsKey(TENANT_COLUMN)) {
      throw new IllegalStateException(domainClass.getName() + " is a TenantRowEntity without column " + TENANT_COLUMN);
    }
  }

  /**
   * 获取（并缓存）类的元数据。
   *
   * @param cls 实体或结果类
   * @return 元数据
   */
  public static EntityMeta of(final Class<?> cls) {
    return CACHE.computeIfAbsent(ClassUtils.getUserClass(cls), EntityMeta::new);
  }

  private static TenantLevel resolveTenantLevel(final Class<?> cls) {
    final List<TenantLevel> levels = new ArrayList<>();
    if (TenantRowEntity.class.isAssignableFrom(cls)) {
      levels.add(TenantLevel.ROW);
    }
    if (TenantTableEntity.class.isAssignableFrom(cls)) {
      levels.add(TenantLevel.TABLE);
    }
    if (TenantSchemaEntity.class.isAssignableFrom(cls)) {
      levels.add(TenantLevel.SCHEMA);
    }
    if (levels.size() > 1) {
      throw new IllegalStateException(cls.getName() + " declares multiple tenant levels: " + levels);
    }
    return levels.isEmpty() ? TenantLevel.NOT : levels.get(0);
  }

  private static List<ColumnMeta> resolveColumns(final Class<?> cls) {
    final List<Class<?>> hierarchy = new ArrayList<>();
    for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
      hierarchy.add(0, c);
    }
    final Map<String, ColumnMeta> result = new LinkedHashMap<>();
    for (Class<?> c : hierarchy) {
      for (Field field : c.getDeclaredFields()) {
        final ColumnMeta column = columnOf(cls, field);
        if (column != null) {
          result.put(field.getName(), column);
        }
      }
    }
    return new ArrayList<>(result.values());
  }

  private static ColumnMeta columnOf(final Class<?> cls, final Field field) {
    if (ColumnMeta.isTransient(field) || field.isSynthetic()) {
      return null;
    }
    final PropertyDescriptor pd = BeanUtils.getPropertyDescriptor(cls, field.getName());
    if (pd == null || pd.getReadMethod() == null || pd.getWriteMethod() == null) {
      return null;
    }
    final Column column = field.getAnnotation(Column.class);
    final String columnName = column != null && !column.name().isBlank() ? column.name()
        : NamingUtils.toSnake(field.getName());
    final String definition = column == null ? "" : column.columnDefinition().toLowerCase(Locale.ROOT).trim();
    final AttributeConverter<Object, Object> converter = converterOf(field);
    final ResolvableType resolved = ResolvableType.forField(field, cls);
    final Class<?> javaType = resolved.resolve(field.getType());
    final boolean declaredJson = definition.startsWith("json");
    final boolean json = converter == null && (declaredJson || !isSimpleType(javaType));
    final String jsonType = declaredJson && !definition.startsWith("jsonb") ? "json" : "jsonb";
    final boolean id = field.isAnnotationPresent(Id.class);
    final boolean insertable = column == null || column.insertable();
    final boolean updatable = !id && (column == null || column.updatable());
    return new ColumnMeta(field.getName(), columnName, javaType, resolved.getType(), id, insertable, updatable, json,
        jsonType, converter, pd.getReadMethod(), pd.getWriteMethod());
  }

  @SuppressWarnings("unchecked")
  private static AttributeConverter<Object, Object> converterOf(final Field field) {
    final Convert convert = field.getAnnotation(Convert.class);
    if (convert == null || convert.disableConversion()) {
      return null;
    }
    final Class<?> converterType = convert.converter();
    if (converterType == void.class || converterType.isInterface()) {
      return null;
    }
    return (AttributeConverter<Object, Object>) BeanUtils.instantiateClass(convert.converter());
  }

  /**
   * 判断是否为 JDBC 可直接绑定/读取的简单类型；非简单类型（集合、Map、自定义对象）默认以 JSON 存储。
   *
   * @param type 类型
   * @return 是否简单类型
   */
  public static boolean isSimpleType(final Class<?> type) {
    return BUILTIN_SIMPLE.computeIfAbsent(type, EntityMeta::isBuiltinSimple) || ConvertibleTypes.isRegistered(type);
  }

  private static boolean isBuiltinSimple(final Class<?> type) {
    return ClassUtils.isPrimitiveOrWrapper(type) || type == String.class || type.isEnum()
        || type == BigDecimal.class || type == BigInteger.class || Number.class.isAssignableFrom(type)
        || Date.class.isAssignableFrom(type) || Temporal.class.isAssignableFrom(type) || type == UUID.class
        || type == byte[].class || CharSequence.class.isAssignableFrom(type);
  }

  /**
   * @return 实体类
   */
  public Class<?> getDomainClass() {
    return domainClass;
  }

  /**
   * @return 表名（未加引号、未带租户后缀）
   */
  public String getTableName() {
    return tableName;
  }

  /**
   * @return 租户级别
   */
  public TenantLevel getTenantLevel() {
    return tenantLevel;
  }

  /**
   * @return 是否逻辑删除
   */
  public boolean isLogicalDelete() {
    return logicalDelete;
  }

  /**
   * @return 是否乐观锁
   */
  public boolean isVersioned() {
    return versioned;
  }

  /**
   * @return 所有列
   */
  public List<ColumnMeta> getColumns() {
    return columns;
  }

  /**
   * 主键是否由应用生成 UUID：{@code @GeneratedValue}（AUTO / UUID 策略）且类型为 String 或 UUID。
   *
   * @return 是否插入时生成 UUID
   */
  public boolean isUuidGenerated() {
    return uuidGenerated;
  }

  /**
   * 主键是否由框架或数据库生成（标注了 {@code @GeneratedValue}）；数据库生成时插入省略主键列并经 RETURNING 取回。
   *
   * @return 是否生成主键
   */
  public boolean isIdGenerated() {
    return idGenerated;
  }

  private static GeneratedValue generatedValue(final Class<?> cls, final ColumnMeta id) {
    final Field field = org.springframework.util.ReflectionUtils.findField(cls, id.property());
    return field == null ? null : field.getAnnotation(GeneratedValue.class);
  }

  private static boolean isUuidGenerated(final Class<?> cls, final ColumnMeta id) {
    final GeneratedValue generated = generatedValue(cls, id);
    if (generated == null) {
      return false;
    }
    final boolean uuidType = id.javaType() == String.class || id.javaType() == java.util.UUID.class;
    if (generated.strategy() == GenerationType.UUID && !uuidType) {
      throw new IllegalStateException(cls.getName() + "." + id.property()
          + ": @GeneratedValue(strategy = UUID) requires a String or java.util.UUID id");
    }
    return uuidType && (generated.strategy() == GenerationType.AUTO || generated.strategy() == GenerationType.UUID);
  }

  /**
   * @return 主键列，可能为 null
   */
  public ColumnMeta getIdColumn() {
    return idColumn;
  }

  /**
   * 主键列，不存在时抛出异常。
   *
   * @return 主键列
   */
  public ColumnMeta requireIdColumn() {
    if (idColumn == null) {
      throw new IllegalStateException(domainClass.getName() + " has no @jakarta.persistence.Id property");
    }
    return idColumn;
  }

  /**
   * 按属性名或列名查找列。
   *
   * @param name 属性名或列名
   * @return 列
   */
  public Optional<ColumnMeta> findColumn(final String name) {
    if (name == null) {
      return Optional.empty();
    }
    final ColumnMeta byProp = byProperty.get(name);
    return byProp != null ? Optional.of(byProp) : Optional.ofNullable(byColumn.get(name.toLowerCase(Locale.ROOT)));
  }

  /**
   * 按结果集列标签查找列（不区分大小写，兼容 {@code user_name} 与 {@code userName}）。
   *
   * @param label 列标签
   * @return 列
   */
  public ColumnMeta columnForLabel(final String label) {
    final String key = label.toLowerCase(Locale.ROOT);
    final ColumnMeta byCol = byColumn.get(key);
    if (byCol != null) {
      return byCol;
    }
    final ColumnMeta byProp = byProperty.get(label);
    return byProp != null ? byProp : byColumn.get(NamingUtils.toSnake(label).toLowerCase(Locale.ROOT));
  }

  /**
   * @return 是否租户隔离
   */
  public boolean isTenantable() {
    return tenantLevel != TenantLevel.NOT;
  }

  @Override
  public String toString() {
    return "EntityMeta[" + domainClass.getSimpleName() + " -> " + tableName + ", tenant=" + tenantLevel
        + ", logicalDelete=" + logicalDelete + ", versioned=" + versioned + "]";
  }
}
