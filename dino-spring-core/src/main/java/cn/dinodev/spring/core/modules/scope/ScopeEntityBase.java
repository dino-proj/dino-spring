// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.scope;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;


import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 范围规则实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_scope}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 * 建议的索引：索引 rule_hash。
 *
 * @author Cody Lu
 * @date 2022-03-31 16:50:16
 */

@Data
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
@NoArgsConstructor
@MappedSuperclass
public abstract class ScopeEntityBase extends EntityBase<Long> {

  @Schema(description = "订单信息")
  @Column(name = "scope_rule", nullable = true, columnDefinition = "jsonb")
  private ScopeRule scopeRule;

  @Schema(description = "规则的Hash值，用于做规则唯一性判断")
  @Column(name = "rule_hash", length = 256, nullable = false, unique = true)
  private String ruleHash;
}
