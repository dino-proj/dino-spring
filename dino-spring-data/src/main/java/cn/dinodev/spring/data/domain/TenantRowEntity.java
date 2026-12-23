// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 基于Row的Tenant实体接口，
 * @author Cody Lu
 */
public interface TenantRowEntity {

  /**
   * 获取租户ID
   * @return
   */
  @Schema(description = "租户ID")
  String getTenantId();

  /**
   * 设置租户ID
   * @param tenantId 租户ID
   */
  void setTenantId(String tenantId);

  /**
   * 实体按租户隔离时设置租户，否则忽略。
   *
   * @param entity 实体
   * @param tenantId 租户ID
   */
  static void assign(Object entity, String tenantId) {
    if (entity instanceof TenantRowEntity tenantEntity) {
      tenantEntity.setTenantId(tenantId);
    }
  }
}
