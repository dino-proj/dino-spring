// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

/**
 * Schema 级租户实体标记：每个租户使用独立的 schema，schema 名由 {@code TenantNaming#schemaName(tenantId)} 决定
 * （默认与租户 ID 相同）。没有租户上下文时访问会抛出异常。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public interface TenantSchemaEntity {
}
