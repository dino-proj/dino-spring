// Copyright 2025 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.framework;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import cn.dinodev.spring.commons.VisualScope;
import cn.dinodev.spring.data.domain.EntityBase;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.FieldNameConstants;

/**
 * 页面布局实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_frame_layout}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 *
 * @author Cody Lu
 */

@Data
@EqualsAndHashCode(callSuper = true)
@FieldNameConstants
@MappedSuperclass
public abstract class LayoutEntityBase extends EntityBase<Long> {
  @Schema(description = "布局标题")
  private String title;

  @Schema(description = "布局的可见范围")
  @Column(name = "access_scope", columnDefinition = "jsonb")
  private VisualScope accessScope;

  @Schema(name = "exclude_scope", description = "布局的排除可见范围")
  @Column(name = "exclude_scope", columnDefinition = "jsonb")
  private VisualScope excludeScope;

  @Schema(description = "布局配置")
  @Column(name = "config", columnDefinition = "jsonb")
  private LayoutConfig config;
}
