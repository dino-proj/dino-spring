// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.jdbc;

/**
 * JSON 列参数的绑定方式。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public enum JsonParameterMode {
  /** 绑定为 {@code org.postgresql.util.PGobject}（PostgreSQL json/jsonb 列）。 */
  PG_OBJECT,
  /** 绑定为 JSON 字符串（MySQL、MariaDB、H2 等）。 */
  STRING
}
