// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.framework;

import java.util.Optional;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 */

public interface PageRepository extends DinoRepository<PageEntityBase, Long> {

  /**
   * 按模板名查询页面
   *
   * @param templateName 模板名
   * @return 页面
   */
  default Optional<PageEntityBase> getOneByTemplateName(String templateName) {
    return findFirst(select().eq(column("template_name"), templateName));
  }
}
