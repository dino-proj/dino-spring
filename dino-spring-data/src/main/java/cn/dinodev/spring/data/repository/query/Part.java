// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import cn.dinodev.sql.Oper;
import cn.dinodev.sql.builder.WhereClause;

/**
 * 派生查询中的一个条件：{@code property + 类型}。
 *
 * @param property 实体属性名
 * @param type 条件类型
 */
record Part(String property, PartType type) {

  /**
   * 把条件应用到 WHERE 构建器。
   *
   * @param where 构建器
   * @param column 已加引号的列名
   * @param args 本条件消费的参数
   */
  void apply(final WhereClause<?> where, final String column, final Object[] args) {
    switch (type) {
      case IS_NULL -> where.isNull(column);
      case IS_NOT_NULL -> where.isNotNull(column);
      case TRUE -> where.eq(column, Boolean.TRUE);
      case FALSE -> where.eq(column, Boolean.FALSE);
      case IN -> where.in(column, toList(args[0]));
      case NOT_IN -> notIn(where, column, toList(args[0]));
      case BETWEEN -> where.where(column, Oper.BETWEEN, Arrays.asList(args[0], args[1]));
      default -> applyComparison(where, column, args[0]);
    }
  }

  /**
   * 空集合的 NOT IN 恒为真：显式写出，避免在 Or 分支中被忽略导致整个分支消失。
   */
  private static void notIn(final WhereClause<?> where, final String column, final List<Object> values) {
    if (values.isEmpty()) {
      where.whereRaw("1 = 1");
    } else {
      where.notIn(column, values);
    }
  }

  private void applyComparison(final WhereClause<?> where, final String column, final Object value) {
    switch (type) {
      // 与 Spring Data 一致：参数为 null 时查询（非）空值
      case NOT -> {
        if (value == null) {
          where.isNotNull(column);
        } else {
          where.ne(column, value);
        }
      }
      case LESS_THAN -> where.lt(column, value);
      case LESS_THAN_EQUAL -> where.lte(column, value);
      case GREATER_THAN -> where.gt(column, value);
      case GREATER_THAN_EQUAL -> where.gte(column, value);
      case LIKE -> where.where(column, Oper.LIKE, text(value));
      case NOT_LIKE -> where.where(column, Oper.NOT_LIKE, text(value));
      case STARTING_WITH -> where.startsWith(column, text(value));
      case ENDING_WITH -> where.endsWith(column, text(value));
      case CONTAINING -> where.like(column, text(value));
      case NOT_CONTAINING -> where.notLike(column, text(value));
      default -> where.eqOrIsNull(column, value);
    }
  }

  /**
   * LIKE 类条件不接受 null / 空白，避免条件被忽略后变成全表查询。
   */
  private String text(final Object value) {
    if (value == null || value.toString().isBlank()) {
      throw new IllegalArgumentException("Derived query condition " + property + " " + type
          + " requires a non-blank value");
    }
    return value.toString();
  }

  private List<Object> toList(final Object value) {
    if (value instanceof Collection<?> col) {
      return new ArrayList<>(col);
    }
    if (value != null && value.getClass().isArray()) {
      final List<Object> list = new ArrayList<>();
      for (int i = 0; i < Array.getLength(value); i++) {
        list.add(Array.get(value, i));
      }
      return list;
    }
    throw new IllegalArgumentException("Derived query condition " + property + " " + type
        + " requires a Collection or array, got " + (value == null ? "null" : value.getClass().getName()));
  }
}
