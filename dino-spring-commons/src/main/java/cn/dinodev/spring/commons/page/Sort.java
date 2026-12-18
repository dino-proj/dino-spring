// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.page;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 排序规则（不可变）。属性名最终会映射为列名，并由 SQL 构建器按标识符校验。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class Sort implements Serializable {

  private static final long serialVersionUID = 1L;

  private static final Sort EMPTY = new Sort(List.of());

  private final List<Order> orders;

  private Sort(final List<Order> orders) {
    this.orders = Collections.unmodifiableList(new ArrayList<>(orders));
  }

  /**
   * @return 不排序
   */
  public static Sort unsorted() {
    return EMPTY;
  }

  /**
   * 按给定顺序排序。
   *
   * @param orders 排序项
   * @return 排序规则
   */
  public static Sort by(final Order... orders) {
    return orders == null || orders.length == 0 ? EMPTY : new Sort(Arrays.asList(orders));
  }

  /**
   * 按给定顺序排序。
   *
   * @param orders 排序项
   * @return 排序规则
   */
  public static Sort by(final List<Order> orders) {
    return orders == null || orders.isEmpty() ? EMPTY : new Sort(orders);
  }

  /**
   * 按属性升序排序。
   *
   * @param properties 属性名
   * @return 排序规则
   */
  public static Sort asc(final String... properties) {
    return by(Arrays.stream(properties).map(Order::asc).toArray(Order[]::new));
  }

  /**
   * 按属性降序排序。
   *
   * @param properties 属性名
   * @return 排序规则
   */
  public static Sort desc(final String... properties) {
    return by(Arrays.stream(properties).map(Order::desc).toArray(Order[]::new));
  }

  /**
   * 追加排序项。
   *
   * @param other 其他排序
   * @return 新的排序规则
   */
  public Sort and(final Sort other) {
    if (other == null || other.isUnsorted()) {
      return this;
    }
    final List<Order> merged = new ArrayList<>(orders);
    merged.addAll(other.orders);
    return new Sort(merged);
  }

  /**
   * @return 排序项（不可变）
   */
  public List<Order> getOrders() {
    return orders;
  }

  /**
   * @return 是否有排序项
   */
  public boolean isSorted() {
    return !orders.isEmpty();
  }

  /**
   * @return 是否无排序项
   */
  public boolean isUnsorted() {
    return orders.isEmpty();
  }

  @Override
  public boolean equals(final Object other) {
    return other instanceof Sort sort && orders.equals(sort.orders);
  }

  @Override
  public int hashCode() {
    return orders.hashCode();
  }

  @Override
  public String toString() {
    return orders.isEmpty() ? "UNSORTED" : orders.toString();
  }

  /**
   * 单个排序项。
   *
   * @param property 属性名（或列名）
   * @param ascending 是否升序
   */
  public record Order(String property, boolean ascending) implements Serializable {

    /**
     * 校验属性名非空。
     *
     * @param property 属性名
     * @param ascending 是否升序
     */
    public Order {
      Objects.requireNonNull(property, "property");
      if (property.isBlank()) {
        throw new IllegalArgumentException("sort property cannot be blank");
      }
    }

    /**
     * @param property 属性名
     * @return 升序排序项
     */
    public static Order asc(final String property) {
      return new Order(property, true);
    }

    /**
     * @param property 属性名
     * @return 降序排序项
     */
    public static Order desc(final String property) {
      return new Order(property, false);
    }

    @Override
    public String toString() {
      return property + (ascending ? ":asc" : ":desc");
    }
  }
}
