// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.service;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;

/**
 *
 * @author Cody Lu
 * @date 2022-06-11 20:51:08
 */

public interface ListServiceBase<T, K extends Serializable> extends ServiceBase<T, K> {

  /**
   * 查询当前作用域内的全部数据
   *
   * @return 数据列表
   */
  default List<T> list() {
    return repository().findAll();
  }

  /**
   * 按 limit / offset 查询
   *
   * @param limit 条数
   * @param offset 偏移
   * @return 数据列表
   */
  default List<T> listLimit(int limit, int offset) {
    var repo = repository();
    return repo.list(repo.select().limit(limit, offset));
  }

  /**
   * 查询前 limit 条
   *
   * @param limit 条数
   * @return 数据列表
   */
  default List<T> listLimit(int limit) {
    return listLimit(limit, 0);
  }

  /**
   * 按主键批量查询
   *
   * @param idList 主键
   * @return 数据列表
   */
  default List<T> listByIds(Collection<K> idList) {
    return repository().findAllById(idList);
  }

  /**
   * 分页查询
   *
   * @param page 分页
   * @return 分页结果
   */
  default Page<T> listPage(PageRequest page) {
    return repository().findAll(page);
  }

  /**
   * 分页查询并映射为指定类型
   *
   * @param <C> 结果类型
   * @param page 分页
   * @param cls 结果类型
   * @return 分页结果
   */
  default <C> Page<C> listPage(PageRequest page, Class<C> cls) {
    var repo = repository();
    return repo.page(repo.select(), page, cls);
  }

  /**
   * 按自定义条件分页查询（主表别名 t）
   *
   * @param search 查询条件
   * @param page 分页
   * @return 分页结果
   */
  default Page<T> listPage(CustomQuery search, PageRequest page) {
    var repo = repository();
    return repo.page(search.buildSql(repo.select("t").column("t.*")), page);
  }

  /**
   * 按自定义条件分页查询并映射为指定类型（主表别名 t）
   *
   * @param <C> 结果类型
   * @param search 查询条件
   * @param page 分页
   * @param cls 结果类型
   * @return 分页结果
   */
  default <C> Page<C> listPage(CustomQuery search, PageRequest page, Class<C> cls) {
    var repo = repository();
    return repo.page(search.buildSql(repo.select("t").column("t.*")), page, cls);
  }

}
