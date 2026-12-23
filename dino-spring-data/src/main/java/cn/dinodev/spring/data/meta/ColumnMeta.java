// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.meta;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Type;

import jakarta.persistence.AttributeConverter;

/**
 * 实体属性与列的映射。
 *
 * @param property 属性名
 * @param column 列名（未加引号）
 * @param javaType 属性类型
 * @param genericType 属性泛型类型（用于 JSON 反序列化）
 * @param id 是否主键
 * @param insertable 是否参与 INSERT
 * @param updatable 是否参与 UPDATE
 * @param json 是否以 JSON 存储
 * @param jsonType JSON 列类型（{@code json} / {@code jsonb}）
 * @param converter 属性转换器（来自 {@code @Convert}），可为 null
 * @param getter 读方法
 * @param setter 写方法
 * @author Cody Lu
 * @since 2026-12-17
 */
public record ColumnMeta(String property, String column, Class<?> javaType, Type genericType, boolean id,
    boolean insertable, boolean updatable, boolean json, String jsonType,
    AttributeConverter<Object, Object> converter, Method getter, Method setter) {

  /** 插入后不再更新的列。 */
  ColumnMeta readOnly() {
    return new ColumnMeta(property, column, javaType, genericType, id, insertable, false, json, jsonType, converter,
        getter, setter);
  }

  /**
   * 读取属性值。
   *
   * @param bean 对象
   * @return 属性值
   */
  public Object get(final Object bean) {
    try {
      return getter.invoke(bean);
    } catch (IllegalAccessException | InvocationTargetException e) {
      throw new IllegalStateException("Cannot read property " + property + " of " + bean.getClass().getName(), e);
    }
  }

  /**
   * 写入属性值。
   *
   * @param bean 对象
   * @param value 值
   */
  public void set(final Object bean, final Object value) {
    try {
      setter.invoke(bean, value);
    } catch (IllegalAccessException | InvocationTargetException e) {
      throw new IllegalStateException("Cannot write property " + property + " of " + bean.getClass().getName(), e);
    }
  }

  static boolean isTransient(final Field field) {
    return java.lang.reflect.Modifier.isTransient(field.getModifiers())
        || java.lang.reflect.Modifier.isStatic(field.getModifiers())
        || field.isAnnotationPresent(jakarta.persistence.Transient.class);
  }
}
