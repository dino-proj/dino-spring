// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.MappedSuperclass;


import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 权限资源实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code iam_resource}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 * 建议的索引：索引 tenant_id；索引 code。
 *
 * @author Cody Lu
 * @date 2022-04-12 13:10:43
 */

@Data
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
@NoArgsConstructor
@MappedSuperclass
public abstract class PermissionEntityBase extends EntityBase<Long> {
  @Column(name = "code", length = 64, nullable = false, unique = true)
  private String code;

  @Column(name = "title", length = 64, nullable = false)
  private String title;

  @Column(name = "remark", length = 255)
  private String remark;

  @Convert(disableConversion = true)
  @Column(name = "actions", columnDefinition = "jsonb")
  private List<Action> actions;
}
