// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import cn.dinodev.spring.data.domain.TenantLevel;

/**
 * 仓库构建器的租户表校验：作用域条件只约束主表，JOIN / FROM / 子查询中按名称引入的其他租户表需要各自受限。
 *
 * <p>在非系统作用域执行前扫描渲染后的 SQL，只检查处于表位置（FROM、JOIN、UPDATE、USING 及逗号分隔的表）的名称：
 * <ul>
 * <li>行级租户表：同一查询块内必须有 {@code 别名.tenant_id = 当前租户}，或与另一个已受限表的 {@code tenant_id} 相等；
 * 条件必须是 WHERE / ON 顶层的 AND 条件（位于 OR 之中的无效），外连接的 ON 只能约束被连接的一侧。</li>
 * <li>表级 / schema 级租户表：必须是当前租户的物理表（表级按默认的 {@code <table>_<租户>} 前缀识别其他租户的表）。</li>
 * </ul>
 * 无法确认受限时一律拒绝；自动带作用域的写法是连接子查询 {@code selectFrom(Other.class, null)}。
 *
 * @author Cody Lu
 * @since 2026-12-22
 */
public final class ScopedSqlGuard {

  private ScopedSqlGuard() {
  }

  /**
   * 校验 SQL 中引用的租户表都限制在当前租户内。
   *
   * @param sql 渲染后的 SQL
   * @param params 按占位符顺序排列的参数
   * @param naming 租户命名策略
   * @param exemptTable 不检查的表（非租户实体自身映射的表），可为 null
   * @throws IllegalStateException 存在未受限的租户表
   * @throws MissingTenantException 引用了租户表但没有当前租户
   */
  public static void check(final String sql, final List<?> params, final TenantNaming naming,
      @Nullable final String exemptTable) {
    if (NativeSqlTenantGuard.findTenantTable(sql) == null) {
      return;
    }
    final TableRule rule = new TableRule(params, naming, exemptTable);
    new SqlScopeScanner(rule).query(SqlNode.parse(sql));
  }

  /** 单条 SQL 的租户表判定规则。 */
  static final class TableRule {

    private final List<?> params;
    private final TenantNaming naming;
    @Nullable
    private final String exempt;

    TableRule(final List<?> params, final TenantNaming naming, @Nullable final String exemptTable) {
      this.params = params;
      this.naming = naming;
      this.exempt = exemptTable == null ? null : exemptTable.toLowerCase(Locale.ROOT);
    }

    /** 是否是需要行级条件的表；表级 / schema 级的表在此直接校验物理名称。 */
    boolean needsRowScope(@Nullable final String schema, final String table) {
      if (table.equals(exempt)) {
        return false;
      }
      final TenantLevel level = NativeSqlTenantGuard.levelOf(table);
      if (level == TenantLevel.ROW) {
        DataScope.requireTenantId(table);
        return true;
      }
      if (level == TenantLevel.SCHEMA) {
        if (!naming.schemaName(safeTenant(table)).equalsIgnoreCase(schema)) {
          throw new IllegalStateException("Tenant table " + table + " must be qualified with the schema of the current "
              + "tenant; use selectFrom(Entity.class, alias) or DataScope.runAsSystem(...)");
        }
      } else if (level == TenantLevel.TABLE && !isCurrentTenantTable(table)) {
        throw new IllegalStateException("Table " + table + " does not belong to the current tenant; "
            + "use selectFrom(Entity.class, alias) or DataScope.runAsSystem(...)");
      }
      return false;
    }

    private boolean isCurrentTenantTable(final String table) {
      final String tenant = safeTenant(table);
      return NativeSqlTenantGuard.tables(TenantLevel.TABLE).stream()
          .anyMatch(base -> naming.tableName(base, tenant).equalsIgnoreCase(table));
    }

    private static String safeTenant(final String table) {
      return TenantNaming.requireSafe(DataScope.requireTenantId(table));
    }

    /** 占位符或字面量的值是否是当前租户。 */
    boolean isCurrentTenant(final SqlNode value) {
      final Object actual = switch (value.kind()) {
        case PARAM -> value.param() < params.size() ? params.get(value.param()) : null;
        case LITERAL -> value.text();
        default -> null;
      };
      return actual != null && actual.toString().equals(DataScope.requireTenantId("tenant_id"));
    }

    static IllegalStateException unscoped(final String table) {
      return new IllegalStateException("Tenant table " + table + " is joined without a tenant condition; join the scoped "
          + "sub query selectFrom(Entity.class, null), add \"alias.tenant_id = t.tenant_id\" to the ON clause, "
          + "or use DataScope.runAsSystem(...)");
    }
  }
}
