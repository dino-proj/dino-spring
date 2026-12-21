// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.page;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 分页结果（不可变）。
 *
 * @param <T> 元素类型
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class Page<T> implements Serializable {

  private static final long serialVersionUID = 1L;

  private final List<T> content;
  private final PageRequest pageable;
  private final long total;

  private Page(final List<T> content, final PageRequest pageable, final long total) {
    this.content = Collections.unmodifiableList(new ArrayList<>(content));
    this.pageable = Objects.requireNonNull(pageable, "pageable");
    this.total = total;
  }

  /**
   * @param <T> 元素类型
   * @param content 当前页数据
   * @param pageable 分页请求
   * @param total 总条数
   * @return 分页结果
   */
  public static <T> Page<T> of(final List<T> content, final PageRequest pageable, final long total) {
    return new Page<>(content == null ? List.of() : content, pageable, total);
  }

  /**
   * @param <T> 元素类型
   * @param pageable 分页请求
   * @return 空分页
   */
  public static <T> Page<T> empty(final PageRequest pageable) {
    return new Page<>(List.of(), pageable, 0);
  }

  /**
   * 转换元素类型。
   *
   * @param <R> 目标类型
   * @param converter 转换函数
   * @return 新的分页结果
   */
  public <R> Page<R> map(final Function<? super T, ? extends R> converter) {
    return new Page<>(content.stream().<R>map(converter).toList(), pageable, total);
  }

  /**
   * @return 当前页数据（不可变）
   */
  public List<T> getContent() {
    return content;
  }

  /**
   * 当前页是否没有数据。
   *
   * @return 没有数据返回 true
   */
  public boolean isEmpty() {
    return content.isEmpty();
  }

  /**
   * 当前页是否有数据。
   *
   * @return 有数据返回 true
   */
  public boolean hasContent() {
    return !content.isEmpty();
  }

  /**
   * @return 总条数
   */
  public long getTotalElements() {
    return total;
  }

  /**
   * @return 总页数
   */
  public long getTotalPages() {
    return (total + pageable.getPageSize() - 1) / pageable.getPageSize();
  }

  /**
   * @return 页码，从 0 开始
   */
  public int getNumber() {
    return pageable.getPageNumber();
  }

  /**
   * @return 每页条数
   */
  public int getSize() {
    return pageable.getPageSize();
  }

  /**
   * @return 分页请求
   */
  public PageRequest getPageable() {
    return pageable;
  }

  @Override
  public String toString() {
    return "Page[" + getNumber() + "/" + getTotalPages() + ", total=" + total + ", content=" + content.size() + "]";
  }
}
