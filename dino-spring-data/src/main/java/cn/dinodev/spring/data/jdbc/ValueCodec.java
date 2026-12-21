// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.jdbc;

import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.lang.reflect.Type;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.TypeDescriptor;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

import cn.dinodev.spring.data.meta.ColumnMeta;
import cn.dinodev.spring.data.meta.ConvertibleTypes;
import cn.dinodev.spring.data.meta.EntityMeta;

/**
 * Java 值与 JDBC 值之间的转换。
 * <ul>
 *   <li>写入：{@code @Convert} 转换器 → JSON 列（Jackson 序列化）→ 简单类型原样 → 枚举 {@code name()} →
 *       可转为字符串的自定义类型（{@code dataConversionService}）；</li>
 *   <li>读取：{@code @Convert} 转换器 → JSON 列（按属性泛型反序列化）→ 类型兼容原样 →
 *       {@code dataConversionService} 转换。</li>
 * </ul>
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public class ValueCodec {

  private final ObjectMapper objectMapper;
  private final ConversionService conversionService;
  private final JsonParameterMode jsonMode;
  private final Map<Type, JavaType> javaTypes = new ConcurrentHashMap<>();

  /**
   * @param objectMapper JSON 序列化
   * @param conversionService 类型转换
   * @param jsonMode JSON 参数绑定方式
   */
  public ValueCodec(final ObjectMapper objectMapper, final ConversionService conversionService,
      final JsonParameterMode jsonMode) {
    this.objectMapper = objectMapper;
    this.conversionService = conversionService;
    this.jsonMode = jsonMode;
  }

  /**
   * 将属性值转换为 JDBC 参数。
   *
   * @param column 列
   * @param value 属性值
   * @return JDBC 参数
   */
  public Object toDb(final ColumnMeta column, final Object value) {
    if (value == null) {
      return null;
    }
    if (column.converter() != null) {
      return column.converter().convertToDatabaseColumn(value);
    }
    if (column.json()) {
      // String 类型的属性保存的是 JSON 文本，原样写入；其他类型（含 Object 中的字符串值）一律序列化
      return CharSequence.class.isAssignableFrom(column.javaType()) ? toJsonParameter(value, column.jsonType())
          : toJsonParameter(serialize(value), column.jsonType());
    }
    return toDbParameter(value);
  }

  /**
   * 将任意条件参数转换为 JDBC 参数（枚举、可转字符串的自定义类型）。
   *
   * @param value 值
   * @return JDBC 参数
   */
  public Object toDbParameter(final Object value) {
    if (value == null) {
      return null;
    }
    final Class<?> type = value.getClass();
    // 注册了字符串转换器的类型（含枚举，如 Scope、UserType）优先使用转换器
    if (ConvertibleTypes.isRegistered(type) && conversionService.canConvert(type, String.class)) {
      return conversionService.convert(value, String.class);
    }
    if (value instanceof Enum<?> enumValue) {
      return enumValue.name();
    }
    if (EntityMeta.isSimpleType(type)) {
      return value;
    }
    if (conversionService.canConvert(type, String.class)) {
      return conversionService.convert(value, String.class);
    }
    return value;
  }

  /**
   * 将对象序列化为 JSON 参数；字符串视为已经是 JSON 文本。
   *
   * @param value 值
   * @param jsonType {@code json} 或 {@code jsonb}
   * @return JDBC 参数
   */
  public Object toJsonParameter(final Object value, final String jsonType) {
    final String json = value instanceof CharSequence cs ? cs.toString() : serialize(value);
    if (jsonMode == JsonParameterMode.PG_OBJECT) {
      return PgObjects.create(jsonType, json);
    }
    return json;
  }

  private String serialize(final Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException e) {
      throw new IllegalArgumentException("Cannot serialize value to JSON: " + value.getClass().getName(), e);
    }
  }

  /**
   * 将 JDBC 值转换为属性值。
   *
   * @param column 列
   * @param raw JDBC 值
   * @return 属性值
   */
  public Object fromDb(final ColumnMeta column, final Object raw) {
    if (raw == null) {
      return null;
    }
    if (column.converter() != null) {
      return column.converter().convertToEntityAttribute(raw);
    }
    if (column.json()) {
      final String text = jsonText(raw);
      if (text == null || text.isBlank()) {
        return null;
      }
      if (column.javaType() == String.class) {
        return text;
      }
      try {
        return objectMapper.readValue(text,
            javaTypes.computeIfAbsent(column.genericType(), objectMapper::constructType));
      } catch (JacksonException e) {
        throw new IllegalStateException("Cannot read JSON column " + column.column() + " as " + column.genericType(),
            e);
      }
    }
    return convert(raw, column.javaType());
  }

  /**
   * 转换单个 JDBC 值为目标类型。
   *
   * @param <R> 目标类型
   * @param raw JDBC 值
   * @param target 目标类型
   * @return 转换结果
   */
  @SuppressWarnings("unchecked")
  public <R> R convert(final Object raw, final Class<R> target) {
    if (raw == null) {
      return null;
    }
    final Class<?> boxed = org.springframework.util.ClassUtils.resolvePrimitiveIfNecessary(target);
    // date / time 列的 java.sql.Date / Time 不支持 toInstant()；目标为 java.util.Date 时统一为 Timestamp，
    // 与 Spring JdbcUtils（getTimestamp）及 timestamp 列的结果一致
    if (boxed == java.util.Date.class && (raw instanceof java.sql.Date || raw instanceof java.sql.Time)) {
      return (R) new java.sql.Timestamp(((java.util.Date) raw).getTime());
    }
    if (boxed.isInstance(raw)) {
      return (R) raw;
    }
    Object value = raw;
    if (PgObjects.isPgObject(raw) || raw instanceof Clob || raw instanceof byte[] && boxed == String.class) {
      value = jsonText(raw);
    }
    if (boxed.isInstance(value)) {
      return (R) value;
    }
    if (!EntityMeta.isSimpleType(boxed) && value instanceof String text && !Collection.class.isAssignableFrom(boxed)
        && !conversionService.canConvert(String.class, boxed)) {
      try {
        return (R) objectMapper.readValue(text, boxed);
      } catch (JacksonException e) {
        throw new IllegalStateException("Cannot read JSON as " + boxed.getName(), e);
      }
    }
    return (R) conversionService.convert(value, TypeDescriptor.forObject(value), TypeDescriptor.valueOf(boxed));
  }

  private static String jsonText(final Object raw) {
    if (raw instanceof String text) {
      return text;
    }
    if (raw instanceof byte[] bytes) {
      return new String(bytes, StandardCharsets.UTF_8);
    }
    if (raw instanceof Clob clob) {
      try {
        return clob.getSubString(1, (int) clob.length());
      } catch (SQLException e) {
        throw new IllegalStateException("Cannot read CLOB", e);
      }
    }
    if (PgObjects.isPgObject(raw)) {
      return PgObjects.value(raw);
    }
    return raw.toString();
  }
}
