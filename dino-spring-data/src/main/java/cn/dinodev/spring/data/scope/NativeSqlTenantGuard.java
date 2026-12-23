// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import cn.dinodev.spring.data.domain.TenantLevel;

/**
 * 原生 SQL 的租户表识别：记录所有租户实体的表名，扫描 SQL 中的标识符判断是否引用了租户表。
 *
 * <p>框架无法为原生 SQL 自动追加租户条件，因此引用租户表的原生 SQL 只能在 {@link DataScope#runAsSystem} 中执行。
 * 扫描时忽略字符串字面量、注释与 dollar-quote 内容；标识符（含加引号的）不区分大小写。
 * 表级租户（物理表名为 {@code <table>_<租户>}）按前缀匹配。识别偏保守：同名的列或别名也会被视为引用（需显式系统作用域）。
 *
 * @author Cody Lu
 */
public final class NativeSqlTenantGuard {

  /** 小写表名 → 租户级别（行级 / schema 级按表名匹配，表级按前缀匹配）。 */
  private static final Map<String, TenantLevel> TENANT_TABLES = new ConcurrentHashMap<>();

  /** 非租户实体的表名：避免与表级租户的前缀（{@code <table>_}）混淆。 */
  private static final Set<String> OTHER_TABLES = ConcurrentHashMap.newKeySet();

  private NativeSqlTenantGuard() {
  }

  /**
   * 登记实体的表名（由实体元数据解析时调用）。
   *
   * @param table 基础表名
   * @param level 租户级别
   */
  public static void register(final String table, final TenantLevel level) {
    final String name = table.toLowerCase(Locale.ROOT);
    if (level == TenantLevel.NOT) {
      OTHER_TABLES.add(name);
    } else {
      TENANT_TABLES.put(name, level);
    }
  }

  /** 表名（小写）对应的租户级别；表级租户的物理表按前缀识别，不是租户表时为 {@link TenantLevel#NOT}。 */
  static TenantLevel levelOf(final String table) {
    final TenantLevel exact = TENANT_TABLES.get(table);
    if (exact != null) {
      return exact;
    }
    final boolean physical = !OTHER_TABLES.contains(table)
        && tables(TenantLevel.TABLE).stream().anyMatch(base -> table.startsWith(base + "_"));
    return physical ? TenantLevel.TABLE : TenantLevel.NOT;
  }

  /** 指定级别的租户表名（小写）。 */
  static Set<String> tables(final TenantLevel level) {
    return TENANT_TABLES.entrySet().stream().filter(e -> e.getValue() == level).map(Map.Entry::getKey)
        .collect(Collectors.toSet());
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
    int pos = 0;
    while (pos < sql.length()) {
      final int skipped = skipNonCode(sql, pos);
      if (skipped != pos) {
        pos = skipped;
        continue;
      }
      final char ch = sql.charAt(pos);
      if (ch == '"' || ch == '`') {
        final int end = skipQuoted(sql, pos, ch);
        final String quote = String.valueOf(ch);
        final String hit = match(sql.substring(pos + 1, Math.max(pos + 1, end - 1)).replace(quote + quote, quote));
        if (hit != null) {
          return hit;
        }
        pos = end;
      } else if (Character.isLetter(ch) || ch == '_') {
        final int end = identifierEnd(sql, pos);
        final String hit = match(sql.substring(pos, end));
        if (hit != null) {
          return hit;
        }
        pos = end;
      } else {
        pos++;
      }
    }
    return null;
  }

  /** 跳过字符串字面量、注释与 dollar-quote；不是这些结构时原样返回 pos。 */
  static int skipNonCode(final String sql, final int pos) {
    final char ch = sql.charAt(pos);
    final char next = pos + 1 < sql.length() ? sql.charAt(pos + 1) : '\0';
    if (ch == '\'') {
      return skipQuoted(sql, pos, '\'');
    }
    if (ch == '-' && next == '-') {
      final int eol = sql.indexOf('\n', pos);
      return eol < 0 ? sql.length() : eol + 1;
    }
    if (ch == '/' && next == '*') {
      final int end = sql.indexOf("*/", pos + 2);
      return end < 0 ? sql.length() : end + 2;
    }
    if (ch == '$') {
      final String tag = dollarTag(sql, pos);
      if (tag != null) {
        final int end = sql.indexOf(tag, pos + tag.length());
        return end < 0 ? sql.length() : end + tag.length();
      }
    }
    return pos;
  }

  static int identifierEnd(final String sql, final int start) {
    int end = start + 1;
    while (end < sql.length() && (Character.isLetterOrDigit(sql.charAt(end)) || sql.charAt(end) == '_'
        || sql.charAt(end) == '$')) {
      end++;
    }
    return end;
  }

  @Nullable
  private static String match(final String identifier) {
    final String name = identifier.toLowerCase(Locale.ROOT);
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
  static int skipQuoted(final String sql, final int start, final char quote) {
    int pos = start + 1;
    while (pos < sql.length()) {
      if (sql.charAt(pos) == quote) {
        if (pos + 1 < sql.length() && sql.charAt(pos + 1) == quote) {
          pos += 2;
          continue;
        }
        return pos + 1;
      }
      pos++;
    }
    return sql.length();
  }

  /** PostgreSQL dollar-quote 开始标记（如 {@code $$}、{@code $body$}），不是则返回 null（如 {@code $1}）。 */
  @Nullable
  private static String dollarTag(final String sql, final int start) {
    int pos = start + 1;
    while (pos < sql.length() && (Character.isLetterOrDigit(sql.charAt(pos)) || sql.charAt(pos) == '_')) {
      if (pos == start + 1 && Character.isDigit(sql.charAt(pos))) {
        return null;
      }
      pos++;
    }
    return pos < sql.length() && sql.charAt(pos) == '$' ? sql.substring(start, pos + 1) : null;
  }
}
