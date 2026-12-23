// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.framework;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;


import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;
import lombok.experimental.FieldNameConstants;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 页面实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_frame_page}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 *
 * @author Cody Lu
 * @author JL
 */

@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@FieldNameConstants
@MappedSuperclass
public abstract class PageEntityBase extends EntityBase<Long> {

  @Schema(title = "页面标题")
  @Column(name = "title", length = 64)
  private String title;

  @Schema(title = "页面对应的模板")
  @Column(name = "template_name", length = 64)
  private String templateName;

  @Schema(title = "页面的配置属性", type = "json")
  @Column(name = "config", columnDefinition = "jsonb")
  private PageConfig config;

}
