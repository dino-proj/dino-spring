// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.token;


import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.FieldNameConstants;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 访问令牌实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_token}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 *
 * @author Cody Lu
 */

@Data
@EqualsAndHashCode(callSuper = true)
@MappedSuperclass
@FieldNameConstants
public abstract class TokenEntityBase extends EntityBase<String> {

  @Schema(description = "Token标签，用于区分不同的Token", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
  @Column(length = 128, nullable = true)
  private String label;

  @Schema(description = "用户ID")
  @Column(length = 64)
  private String userId;

  @Schema(description = "用户类型")
  @Column(length = 16)
  private String userType;

  @Schema(description = "访问Token串")
  @Column(length = 128)
  private String token;

  @Schema(description = "刷新Token串")
  @Column(name = "refresh_token", length = 128)
  private String refreshToken;

  @Schema(description = "Token过期时间，单位秒")
  @Column(name = "expires_in")
  private Long expiresIn;

  @Schema(description = "RefreshToken过期时间，单位秒")
  @Column(name = "refresh_expires_in")
  private Long refreshExpiresIn;
}
