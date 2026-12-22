// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import cn.dinodev.spring.data.domain.TenantLevel;

/**
 * 原生 SQL 的租户表识别：记录所有租户实体的表名，扫描 SQL 中的标识符判断是否引用了租户表。
 *
 * <p>框架无法为原生 SQL 自动追加租户条件，因此引用租户表的原生 SQL 只能在 {@link DataScope#runAsSystem} 中执行。
 * 扫描时忽略字符串字面量、注释与 dollar-quote 内容；未加引号的标识符不区分大小写，加引号的按原样比较。
 * 表级租户（物理表名为 {@code <table>_<租户>}）按前缀匹配。识别偏保守：同名的列或别名也会被视为引用（需显式系统作用域）。
 *
 * @author Cody Lu
 */
public final class NativeSqlTenantGuard {

  /** 小写表名 → 租户级别（行级 / schema 级按表名匹配，表级按前缀匹配）。 */
  private static final Map<String, TenantLevel> TENANT_TABLES = new ConcurrentHashMap<>();

  private NativeSqlTenantGuard() {
  }

  /**
   * 登记租户实体的表名（由实体元数据解析时调用）。
   *
   * @param table 基础表名
   * @param level 租户级别
   */
  public static void register(final String table, final TenantLevel level) {
    if (level != TenantLevel.NOT) {
      TENANT_TABLES.put(table.toLowerCase(Locale.ROOT), level);
    }
  }

  /**
   * 查找 SQL 中引用的第一个租户表。
   *
   * @param sql 原生 SQL
   * @return 租户表名，未引用时为 null
   */
  @Nullable
  public static String findTenantTable(final String sql) {
    if (TENANT_TABLES.isEmpty()) {
      return null;
    }
    final int n = sql.length();
    int i = 0;
    while (i < n) {
      final char c = sql.charAt(i);
      if (c == '\'') {
        i = skipQuoted(sql, i, '\'');
      } else if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
        final int eol = sql.indexOf('\n', i);
        i = eol < 0 ? n : eol + 1;
      } else if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
        final int end = sql.indexOf("*/", i + 2);
        i = end < 0 ? n : end + 2;
      } else if (c == '$' && dollarTag(sql, i) != null) {
        final String tag = dollarTag(sql, i);
        final int end = sql.indexOf(tag, i + tag.length());
        i = end < 0 ? n : end + tag.length();
      } else if (c == '"' || c == '`') {
        final int end = skipQuoted(sql, i, c);
        final String hit = match(sql.substring(i + 1, Math.max(i + 1, end - 1)).replace(String.valueOf(c) + c,
            String.valueOf(c)), false);
        if (hit != null) {
          return hit;
        }
        i = end;
      } else if (Character.isLetter(c) || c == '_') {
        int end = i + 1;
        while (end < n && (Character.isLetterOrDigit(sql.charAt(end)) || sql.charAt(end) == '_'
            || sql.charAt(end) == '$')) {
          end++;
        }
        final String hit = match(sql.substring(i, end), true);
        if (hit != null) {
          return hit;
        }
        i = end;
      } else {
        i++;
      }
    }
    return null;
  }

  @Nullable
  private static String match(final String identifier, final boolean caseInsensitive) {
    final String name = caseInsensitive ? identifier.toLowerCase(Locale.ROOT) : identifier;
    if (TENANT_TABLES.containsKey(name)) {
      return identifier;
    }
    for (Map.Entry<String, TenantLevel> e : TENANT_TABLES.entrySet()) {
      if (e.getValue() == TenantLevel.TABLE && name.startsWith(e.getKey() + "_")) {
        return identifier;
      }
    }
    return null;
  }

  /** 返回引号结束后的位置；连续两个引号视为转义。 */
  private static int skipQuoted(final String sql, final int start, final char quote) {
    int i = start + 1;
    while (i < sql.length()) {
      if (sql.charAt(i) == quote) {
        if (i + 1 < sql.length() && sql.charAt(i + 1) == quote) {
          i += 2;
          continue;
        }
        return i + 1;
      }
      i++;
    }
    return sql.length();
  }

  /** PostgreSQL dollar-quote 开始标记（如 {@code $$}、{@code $body$}），不是则返回 null（如 {@code $1}）。 */
  @Nullable
  private static String dollarTag(final String sql, final int start) {
    int i = start + 1;
    while (i < sql.length() && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '_')) {
      if (i == start + 1 && Character.isDigit(sql.charAt(i))) {
        return null;
      }
      i++;
    }
    return i < sql.length() && sql.charAt(i) == '$' ? sql.substring(start, i + 1) : null;
  }
}
