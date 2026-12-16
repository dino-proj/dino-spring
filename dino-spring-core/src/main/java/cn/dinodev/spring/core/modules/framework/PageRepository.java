// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.framework;

import java.util.Optional;

import cn.dinodev.spring.data.dao.CrudRepositoryBase;
import org.springframework.data.jdbc.repository.query.Query;

/**
 *
 * @author Cody Lu
 */

public interface PageRepository extends CrudRepositoryBase<PageEntity, Long> {

  /**
   * 根据模板查询页面
   * @param tenantId
   * @param templateName
   * @return
   */
  @Query("SELECT * FROM sys_frame_page WHERE tenant_id = :tenantId AND template_name = :templateName")
  Optional<PageEntity> getOneByTemplateName(String tenantId, String templateName);

  /**
   * 根据id查询页面
   * @param tenantId
   * @param id
   * @return
   */
  @Query("SELECT * FROM sys_frame_page WHERE tenant_id = :tenantId AND id = :id")
  Optional<PageEntity> getOneById(String tenantId, Long id);
}
