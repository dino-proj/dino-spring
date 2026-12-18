// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.page;

import java.io.Serializable;
import java.util.Objects;

/**
 * 分页请求（不可变）。页码从 0 开始；也支持任意 offset/limit。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class PageRequest implements Serializable {

  private static final long serialVersionUID = 1L;

  /**
   * 单页最大条数，防止一次请求读取过多数据。
   */
  public static final int MAX_PAGE_SIZE = 10_000;

  private final long offset;
  private final int size;
  private final Sort sort;

  private PageRequest(final long offset, final int size, final Sort sort) {
    if (offset < 0) {
      throw new IllegalArgumentException("offset must not be negative");
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new IllegalArgumentException("page size must be between 1 and " + MAX_PAGE_SIZE + ", got " + size);
    }
    this.offset = offset;
    this.size = size;
    this.sort = sort == null ? Sort.unsorted() : sort;
  }

  /**
   * @param page 页码，从 0 开始
   * @param size 每页条数
   * @return 分页请求
   */
  public static PageRequest of(final int page, final int size) {
    return of(page, size, Sort.unsorted());
  }

  /**
   * @param page 页码，从 0 开始
   * @param size 每页条数
   * @param sort 排序
   * @return 分页请求
   */
  public static PageRequest of(final int page, final int size, final Sort sort) {
    if (page < 0) {
      throw new IllegalArgumentException("page must not be negative");
    }
    return new PageRequest((long) page * size, size, sort);
  }

  /**
   * 按 offset / limit 构造。
   *
   * @param offset 偏移量
   * @param limit 条数
   * @param sort 排序
   * @return 分页请求
   */
  public static PageRequest ofOffset(final long offset, final int limit, final Sort sort) {
    return new PageRequest(offset, limit, sort);
  }

  /**
   * @return 页码（offset / size）
   */
  public int getPageNumber() {
    return (int) (offset / size);
  }

  /**
   * @return 每页条数
   */
  public int getPageSize() {
    return size;
  }

  /**
   * @return 偏移量
   */
  public long getOffset() {
    return offset;
  }

  /**
   * @return 排序
   */
  public Sort getSort() {
    return sort;
  }

  /**
   * @param newSort 新排序
   * @return 替换排序后的分页请求
   */
  public PageRequest withSort(final Sort newSort) {
    return new PageRequest(offset, size, newSort);
  }

  @Override
  public boolean equals(final Object other) {
    return other instanceof PageRequest req && req.offset == offset && req.size == size && req.sort.equals(sort);
  }

  @Override
  public int hashCode() {
    return Objects.hash(offset, size, sort);
  }

  @Override
  public String toString() {
    return "PageRequest[offset=" + offset + ", size=" + size + ", sort=" + sort + "]";
  }
}
