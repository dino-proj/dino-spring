// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.jdbc;

import java.sql.SQLException;

import org.springframework.util.ClassUtils;

/**
 * 以反射方式使用 {@code org.postgresql.util.PGobject}，PostgreSQL 驱动不在类路径时不加载。
 */
final class PgObjects {

  private static final String PG_OBJECT = "org.postgresql.util.PGobject";

  private PgObjects() {
  }

  static boolean available() {
    return ClassUtils.isPresent(PG_OBJECT, PgObjects.class.getClassLoader());
  }

  static boolean isPgObject(final Object value) {
    return value != null && PG_OBJECT.equals(value.getClass().getName());
  }

  static Object create(final String type, final String value) {
    try {
      final org.postgresql.util.PGobject pg = new org.postgresql.util.PGobject();
      pg.setType(type);
      pg.setValue(value);
      return pg;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  static String value(final Object pgObject) {
    return ((org.postgresql.util.PGobject) pgObject).getValue();
  }
}
