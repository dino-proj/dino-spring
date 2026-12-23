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
   * 按模板名查询指定租户的页面
   *
   * @param tenantId 租户ID
   * @param templateName 模板名
   * @return 页面
   */
  default Optional<PageEntityBase> getOneByTemplateName(String tenantId, String templateName) {
    return inTenant(tenantId,
        () -> findFirst(select().eq(column("template_name"), templateName)));
  }

  /**
   * 查询指定租户的页面
   *
   * @param tenantId 租户ID
   * @param id 页面ID
   * @return 页面
   */
  default Optional<PageEntityBase> getOneById(String tenantId, Long id) {
    return inTenant(tenantId, () -> findById(id));
  }
}
