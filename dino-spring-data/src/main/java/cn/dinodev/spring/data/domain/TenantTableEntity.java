// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

/**
 * 表级租户实体标记：每个租户使用独立的表，表名由 {@code TenantNaming#tableName(table, tenantId)} 决定
 * （默认 {@code <table>_<tenantId>}）。没有租户上下文时访问会抛出异常。
 *
 * @author Cody Lu
 */
public interface TenantTableEntity {
}
