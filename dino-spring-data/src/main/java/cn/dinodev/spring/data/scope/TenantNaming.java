// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.regex.Pattern;

/**
 * 表级 / schema 级租户的物理命名策略。默认：表 {@code <table>_<tenantId>}，schema {@code <tenantId>}。
 * 租户 ID 必须匹配 {@code [A-Za-z0-9_]{1,48}}，否则拒绝访问（防止通过租户 ID 注入标识符）。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public interface TenantNaming {

  /** 允许用于物理命名的租户 ID。 */
  Pattern SAFE_TENANT_ID = Pattern.compile("[A-Za-z0-9_]{1,48}");

  /**
   * @param table 基础表名
   * @param tenantId 租户 ID（已校验）
   * @return 租户表名
   */
  default String tableName(final String table, final String tenantId) {
    return table + "_" + tenantId;
  }

  /**
   * @param tenantId 租户 ID（已校验）
   * @return 租户 schema 名
   */
  default String schemaName(final String tenantId) {
    return tenantId;
  }

  /**
   * 校验租户 ID 可用于物理命名。
   *
   * @param tenantId 租户 ID
   * @return 租户 ID
   */
  static String requireSafe(final String tenantId) {
    if (tenantId == null || !SAFE_TENANT_ID.matcher(tenantId).matches()) {
      throw new IllegalArgumentException("Tenant id cannot be used in table/schema name: " + tenantId);
    }
    return tenantId;
  }

  /**
   * @return 默认命名策略
   */
  static TenantNaming defaults() {
    return new TenantNaming() {
    };
  }
}
