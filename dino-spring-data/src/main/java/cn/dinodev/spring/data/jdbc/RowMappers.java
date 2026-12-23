// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.jdbc;

import java.lang.reflect.Constructor;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.util.ReflectionUtils;

import cn.dinodev.spring.commons.projection.InterfaceProjections;
import cn.dinodev.spring.commons.utils.NamingUtils;
import cn.dinodev.spring.data.meta.ColumnMeta;
import cn.dinodev.spring.data.meta.EntityMeta;
import jakarta.persistence.Table;

/**
 * 结果映射：
 * <ul>
 *   <li>简单类型（含可转字符串的自定义类型）：取第一列并转换；</li>
 *   <li>接口：先映射为属性名（驼峰）→ 值的 Map，再生成接口投影；</li>
 *   <li>record：按组件名匹配列（下划线或同名，不区分大小写），经规范构造器创建；缺少的列为 null / 基本类型默认值；</li>
 *   <li>其他类：按 {@link EntityMeta} 将列映射到属性，未知列忽略。</li>
 * </ul>
 * 类型级信息（元数据、构造器）按类型缓存；列下标到属性的映射计划在每次查询的第一行计算，之后各行复用。
 * {@link #forType(Class)} 每次返回新的映射器，因此可以安全地在并发查询中使用。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class RowMappers {

  private final ValueCodec codec;
  private final Map<Class<?>, Shape> shapes = new ConcurrentHashMap<>();

  /**
   * @param codec 值转换
   */
  public RowMappers(final ValueCodec codec) {
    this.codec = codec;
  }

  /**
   * 获取类型对应的行映射器（一次查询使用一个实例）。
   *
   * @param <R> 结果类型
   * @param type 结果类型
   * @return 行映射器
   */
  public <R> RowMapper<R> forType(final Class<R> type) {
    return create(type, false);
  }

  /**
   * 按主键读取与原生 SQL 使用：类型为实体（带 {@code @Table}）时，值为 NULL 的列保留字段声明的默认值，
   * 与 Spring Data 的实体读取一致；其他类型同 {@link #forType(Class)}。
   *
   * @param <R> 目标类型
   * @param type 目标类型
   * @return 行映射
   */
  public <R> RowMapper<R> forEntity(final Class<R> type) {
    return create(type, type.isAnnotationPresent(Table.class));
  }

  @SuppressWarnings("unchecked")
  private <R> RowMapper<R> create(final Class<R> type, final boolean keepDefaults) {
    final Shape shape = shapes.computeIfAbsent(type, Shape::of);
    return (RowMapper<R>) switch (shape.kind) {
      case SIMPLE -> (RowMapper<Object>) (rs, rowNum) -> codec.convert(JdbcUtils.getResultSetValue(rs, 1), type);
      case MAP -> new MapMapper(false, null);
      case INTERFACE -> new MapMapper(true, type);
      case RECORD -> new RecordMapper(shape);
      default -> new BeanMapper(shape, keepDefaults);
    };
  }

  /** 映射种类。 */
  private enum Kind {
    SIMPLE, MAP, INTERFACE, RECORD, BEAN
  }

  /**
   * 类型级、可缓存的映射信息。
   */
  private record Shape(Kind kind, EntityMeta meta, Constructor<?> constructor) {

    static Shape of(final Class<?> type) {
      if (EntityMeta.isSimpleType(type) || type == Object.class) {
        return new Shape(Kind.SIMPLE, null, null);
      }
      if (Map.class.isAssignableFrom(type)) {
        return new Shape(Kind.MAP, null, null);
      }
      if (type.isInterface()) {
        return new Shape(Kind.INTERFACE, null, null);
      }
      if (type.isRecord()) {
        final Class<?>[] types = java.util.Arrays.stream(type.getRecordComponents())
            .map(java.lang.reflect.RecordComponent::getType).toArray(Class<?>[]::new);
        try {
          return new Shape(Kind.RECORD, null, ReflectionUtils.accessibleConstructor(type, types));
        } catch (NoSuchMethodException e) {
          throw new IllegalStateException("No canonical constructor for record " + type.getName(), e);
        }
      }
      final Constructor<?> constructor = BeanUtils.getResolvableConstructor(type);
      ReflectionUtils.makeAccessible(constructor);
      return new Shape(Kind.BEAN, EntityMeta.of(type), constructor);
    }
  }

  /**
   * 映射到 Bean，第一行计算列映射计划。
   */
  private final class BeanMapper implements RowMapper<Object> {

    private final Shape shape;
    private final boolean keepDefaults;
    private ColumnMeta[] plan;

    BeanMapper(final Shape shape, final boolean keepDefaults) {
      this.shape = shape;
      this.keepDefaults = keepDefaults;
    }

    @Override
    public Object mapRow(final ResultSet rs, final int rowNum) throws SQLException {
      if (plan == null) {
        final ResultSetMetaData md = rs.getMetaData();
        plan = new ColumnMeta[md.getColumnCount()];
        for (int i = 0; i < plan.length; i++) {
          plan[i] = shape.meta.columnForLabel(JdbcUtils.lookupColumnName(md, i + 1));
        }
      }
      final Object bean = BeanUtils.instantiateClass(shape.constructor);
      for (int i = 0; i < plan.length; i++) {
        final ColumnMeta column = plan[i];
        if (column != null) {
          final Object value = codec.fromDb(column, JdbcUtils.getResultSetValue(rs, i + 1));
          if (value != null || !keepDefaults) {
            column.set(bean, value);
          }
        }
      }
      return bean;
    }
  }

  /**
   * 映射到 record，第一行计算组件到列下标的映射。
   */
  private final class RecordMapper implements RowMapper<Object> {

    private final Shape shape;
    private int[] plan;

    RecordMapper(final Shape shape) {
      this.shape = shape;
    }

    @Override
    public Object mapRow(final ResultSet rs, final int rowNum) throws SQLException {
      final java.lang.reflect.RecordComponent[] components = shape.constructor.getDeclaringClass()
          .getRecordComponents();
      if (plan == null) {
        final ResultSetMetaData md = rs.getMetaData();
        final Map<String, Integer> byLabel = new java.util.HashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++) {
          byLabel.putIfAbsent(JdbcUtils.lookupColumnName(md, i).toLowerCase(Locale.ROOT), i);
        }
        plan = new int[components.length];
        for (int i = 0; i < components.length; i++) {
          final String name = components[i].getName();
          plan[i] = byLabel.getOrDefault(NamingUtils.toSnake(name).toLowerCase(Locale.ROOT),
              byLabel.getOrDefault(name.toLowerCase(Locale.ROOT), 0));
        }
      }
      final Object[] args = new Object[components.length];
      for (int i = 0; i < components.length; i++) {
        final Class<?> type = components[i].getType();
        final Object value = plan[i] == 0 ? null : codec.convert(JdbcUtils.getResultSetValue(rs, plan[i]), type);
        args[i] = value == null && type.isPrimitive() ? primitiveDefault(type) : value;
      }
      return BeanUtils.instantiateClass(shape.constructor, args);
    }
  }

  private static Object primitiveDefault(final Class<?> type) {
    return java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(type, 1), 0);
  }

  /**
   * 映射到 Map 或接口投影，第一行计算键名。
   */
  private static final class MapMapper implements RowMapper<Object> {

    private final boolean camel;
    private final Class<?> projection;
    private String[] keys;

    MapMapper(final boolean camel, final Class<?> projection) {
      this.camel = camel;
      this.projection = projection;
    }

    @Override
    public Object mapRow(final ResultSet rs, final int rowNum) throws SQLException {
      if (keys == null) {
        final ResultSetMetaData md = rs.getMetaData();
        keys = new String[md.getColumnCount()];
        for (int i = 0; i < keys.length; i++) {
          final String label = JdbcUtils.lookupColumnName(md, i + 1);
          keys[i] = camel ? NamingUtils.toCamel(label.toLowerCase(Locale.ROOT)) : label;
        }
      }
      final Map<String, Object> map = new LinkedHashMap<>(keys.length * 2);
      for (int i = 0; i < keys.length; i++) {
        map.put(keys[i], JdbcUtils.getResultSetValue(rs, i + 1));
      }
      return projection == null ? map : InterfaceProjections.create(projection, map);
    }
  }
}
