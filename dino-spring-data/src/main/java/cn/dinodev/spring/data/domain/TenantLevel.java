// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

/**
 * 租户隔离级别，由实体实现的标记接口决定。
 *
 * @author Cody Lu
 */
public enum TenantLevel {
  /** 独立 schema：{@link TenantSchemaEntity}。 */
  SCHEMA,
  /** 独立表：{@link TenantTableEntity}。 */
  TABLE,
  /** 行级：{@link TenantRowEntity}，按 {@code tenant_id} 列过滤。 */
  ROW,
  /** 非租户表。 */
  NOT
}
