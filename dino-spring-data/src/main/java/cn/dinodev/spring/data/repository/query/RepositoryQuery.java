// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * 仓库接口抽象方法的查询实现（派生查询、声明式原生 SQL）。
 *
 * @author Cody Lu
 */
public interface RepositoryQuery {

  /**
   * 执行查询。
   *
   * @param repository 仓库
   * @param args 方法参数
   * @return 结果
   */
  Object execute(DinoRepository<?, ?> repository, Object[] args);
}
