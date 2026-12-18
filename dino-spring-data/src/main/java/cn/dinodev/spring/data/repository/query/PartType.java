// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.util.List;

/**
 * 派生查询中单个条件的类型及方法名关键字（与 Spring Data 命名一致）。
 */
enum PartType {
  IS_NOT_NULL(0, "IsNotNull", "NotNull"),
  IS_NULL(0, "IsNull", "Null"),
  NOT_IN(1, "IsNotIn", "NotIn"),
  IN(1, "IsIn", "In"),
  NOT_LIKE(1, "IsNotLike", "NotLike"),
  LIKE(1, "IsLike", "Like"),
  STARTING_WITH(1, "IsStartingWith", "StartingWith", "StartsWith"),
  ENDING_WITH(1, "IsEndingWith", "EndingWith", "EndsWith"),
  NOT_CONTAINING(1, "IsNotContaining", "NotContaining", "NotContains"),
  CONTAINING(1, "IsContaining", "Containing", "Contains"),
  LESS_THAN_EQUAL(1, "IsLessThanEqual", "LessThanEqual"),
  LESS_THAN(1, "IsLessThan", "LessThan", "IsBefore", "Before"),
  GREATER_THAN_EQUAL(1, "IsGreaterThanEqual", "GreaterThanEqual"),
  GREATER_THAN(1, "IsGreaterThan", "GreaterThan", "IsAfter", "After"),
  BETWEEN(2, "IsBetween", "Between"),
  TRUE(0, "IsTrue", "True"),
  FALSE(0, "IsFalse", "False"),
  NOT(1, "IsNot", "Not"),
  EQUALS(1, "IsEquals", "Equals", "Is"),
  SIMPLE(1);

  private final int argumentCount;
  private final List<String> words;

  PartType(final int argumentCount, final String... words) {
    this.argumentCount = argumentCount;
    this.words = List.of(words);
  }

  int arity() {
    return argumentCount;
  }

  List<String> keywords() {
    return words;
  }
}
