// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;


import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldNameConstants;
import lombok.experimental.SuperBuilder;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 用户与角色的关系实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code iam_user_role}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 * 建议的索引：唯一索引 user_type,user_id,role_id。
 *
 * @author Cody Lu
 * @date 2022-04-01 08:05:31
 */

@Data
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@FieldNameConstants
@MappedSuperclass
public abstract class UserRoleEntityBase extends EntityBase<Long> {

  @Schema(description = "用户类型", requiredMode = RequiredMode.REQUIRED, maxLength = 64)
  @Column(name = "user_type", length = 64, nullable = false)
  private String userType;

  @Schema(description = "用户ID", requiredMode = RequiredMode.REQUIRED, maxLength = 64)
  @Column(name = "user_id", length = 64, nullable = false)
  private String userId;

  @Schema(description = "角色ID", requiredMode = RequiredMode.REQUIRED)
  @Column(name = "role_id", nullable = false)
  private Long roleId;
}
