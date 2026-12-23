// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.util.Locale;

import cn.dinodev.spring.data.domain.TenantLevel;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.ScopedSqlGuard;
import cn.dinodev.spring.data.scope.TenantNaming;
import cn.dinodev.sql.SqlBuilder;
import cn.dinodev.sql.SqlFragment;
import cn.dinodev.sql.builder.InsertSqlBuilder;
import cn.dinodev.sql.builder.SetClause;

/**
 * 记录由仓库创建（已施加作用域）的构建器；仓库只执行这些构建器，系统作用域除外。
 */
final class ScopedBuilders {

  // 无锁、弱引用键：仓库发出的构建器在执行前查询，构建器被回收后条目自动清理
  private static final WeakIdentityMap<SqlBuilder, EntityMeta> ISSUED = new WeakIdentityMap<>();

  private ScopedBuilders() {
  }

  static <B extends SqlBuilder> B issue(final B builder, final EntityMeta origin) {
    ISSUED.put(builder, origin);
    return builder;
  }

  static void requireScoped(final SqlBuilder builder) {
    if (builder == null) {
      throw new IllegalArgumentException("sql builder cannot be null");
    }
    if (DataScope.isSystem()) {
      return;
    }
    final EntityMeta origin = ISSUED.get(builder);
    if (origin == null) {
      throw new IllegalStateException("SQL builder was not created by a repository (select()/update()/insert()/"
          + "hardDelete()); execute it inside DataScope.runAsSystem(...) if bypassing data scopes is intended");
    }
    // 作用域条件只约束 WHERE；限定列名可写入 JOIN 的其他表（MySQL），改写租户列或 upsert 覆盖已有行都会绕过作用域
    if (builder instanceof SetClause<?> set && set.assignedColumns().stream().anyMatch(ScopedBuilders::isQualified)) {
      throw new IllegalStateException("Qualified columns (t.col) cannot be assigned in repository builders of "
          + origin.getTableName() + "; use DataScope.runAsSystem(...) for multi-table updates");
    }
    if (origin.getTenantLevel() == TenantLevel.ROW && builder instanceof SetClause<?> set && !isInsertPreset(builder)
        && set.assignedColumns().stream().anyMatch(ScopedBuilders::isTenantColumn)) {
      throw new IllegalStateException("Tenant column cannot be assigned in UPDATE of " + origin.getTableName());
    }
    if ((origin.getTenantLevel() == TenantLevel.ROW || origin.isLogicalDelete())
        && builder instanceof InsertSqlBuilder insert && insert.updatesOnConflict()) {
      throw new IllegalStateException("INSERT ... ON CONFLICT DO UPDATE on " + origin.getTableName()
          + " could overwrite rows outside the data scope; use DataScope.runAsSystem(...) explicitly");
    }
  }

  /** 校验渲染后的 SQL 中通过 JOIN / FROM / 子查询引入的租户表也限制在当前租户内。 */
  static void requireScopedTables(final SqlBuilder builder, final SqlFragment fragment, final TenantNaming naming) {
    if (DataScope.isSystem()) {
      return;
    }
    final EntityMeta origin = ISSUED.get(builder);
    final String exempt = origin != null && origin.getTenantLevel() == TenantLevel.NOT ? origin.getTableName() : null;
    ScopedSqlGuard.check(fragment.sql(), fragment.params(), naming, exempt);
  }

  private static boolean isInsertPreset(final SqlBuilder builder) {
    return builder instanceof InsertSqlBuilder;
  }

  private static String unquote(final String column) {
    return column.replace("\"", "").replace("`", "").toLowerCase(Locale.ROOT);
  }

  private static boolean isQualified(final String column) {
    return unquote(column).indexOf('.') >= 0;
  }

  private static boolean isTenantColumn(final String column) {
    final String name = unquote(column);
    return EntityMeta.TENANT_COLUMN.equals(name.substring(name.lastIndexOf('.') + 1));
  }
}
