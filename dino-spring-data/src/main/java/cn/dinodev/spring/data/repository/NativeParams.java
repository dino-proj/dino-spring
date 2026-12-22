// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.jdbc.core.StatementCreatorUtils;

/**
 * 原生 SQL（{@link DinoRepository#nativeQuery} 等）的命名参数工具。
 *
 * <pre>{@code
 * nativeQuery("SELECT * FROM t WHERE (:kw IS NULL OR name = :kw) AND id IN (:ids)",
 *     NativeParams.of("kw", NativeParams.typed(kw, String.class), "ids", ids), T.class);
 * }</pre>
 *
 * @author Cody Lu
 */
public final class NativeParams {

  private NativeParams() {
  }

  /**
   * 按「参数名、参数值」成对构造参数，值可以为 null（{@code Map.of} 不允许）。
   *
   * @param namesAndValues 依次为参数名、参数值
   * @return 参数 Map（保持声明顺序）
   */
  public static Map<String, Object> of(final Object... namesAndValues) {
    if (namesAndValues.length % 2 != 0) {
      throw new IllegalArgumentException("NativeParams.of requires name/value pairs");
    }
    final Map<String, Object> params = new LinkedHashMap<>();
    for (int i = 0; i < namesAndValues.length; i += 2) {
      if (!(namesAndValues[i] instanceof String name) || name.isBlank()) {
        throw new IllegalArgumentException("Parameter name at index " + i + " must be a non-blank String");
      }
      params.put(name, namesAndValues[i + 1]);
    }
    return params;
  }

  /**
   * 按声明类型绑定 null：数据库无法从上下文推断类型的位置（如 {@code :p IS NULL}、函数参数）需要带类型的 null。
   * 非 null 值原样返回。
   *
   * @param value 参数值
   * @param type 参数的 Java 类型
   * @return 参数值，或带 SQL 类型的 null
   */
  public static Object typed(final Object value, final Class<?> type) {
    return value != null ? value
        : new SqlParameterValue(StatementCreatorUtils.javaTypeToSqlParameterType(type), null);
  }
}
