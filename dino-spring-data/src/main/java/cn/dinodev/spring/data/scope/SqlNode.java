// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * 粗粒度的 SQL 语法节点：括号与 {@code CASE ... END} 归为嵌套的 {@link Kind#GROUP}，其余为单个词法单元。
 *
 * @param kind 类型
 * @param text 标识符（小写）、符号或字面量内容
 * @param param 占位符序号（从 0 开始），非占位符为 -1
 * @param children 分组内的节点
 */
record SqlNode(Kind kind, String text, int param, List<SqlNode> children) {

  /** 节点类型。 */
  enum Kind {
    /** 未加引号的标识符或关键字。 */
    WORD,
    /** 加引号的标识符。 */
    QUOTED,
    /** 字面量。 */
    LITERAL,
    /** 占位符。 */
    PARAM,
    /** 其他符号。 */
    SYMBOL,
    /** 括号或 CASE 分组。 */
    GROUP
  }

  private static SqlNode of(final Kind kind, final String text) {
    return new SqlNode(kind, text, -1, List.of());
  }

  boolean isIdentifier() {
    return kind == Kind.WORD || kind == Kind.QUOTED;
  }

  boolean isSymbol(final char symbol) {
    return kind == Kind.SYMBOL && text.charAt(0) == symbol;
  }

  /** 解析 SQL，忽略注释；括号不匹配时按已有内容归组。 */
  static List<SqlNode> parse(final String sql) {
    final List<SqlNode> root = new ArrayList<>();
    final Deque<List<SqlNode>> stack = new ArrayDeque<>();
    stack.push(root);
    int params = 0;
    int pos = 0;
    while (pos < sql.length()) {
      final char ch = sql.charAt(pos);
      final int skipped = NativeSqlTenantGuard.skipNonCode(sql, pos);
      int end = pos + 1;
      if (skipped > pos) {
        end = skipped;
        if (ch == '\'') {
          stack.peek().add(of(Kind.LITERAL, unquote(sql, pos, end)));
        } else if (ch == '$') {
          stack.peek().add(of(Kind.LITERAL, sql.substring(pos, end)));
        }
      } else if (ch == '"' || ch == '`') {
        end = NativeSqlTenantGuard.skipQuoted(sql, pos, ch);
        stack.peek().add(of(Kind.QUOTED, unquote(sql, pos, end).toLowerCase(Locale.ROOT)));
      } else if (Character.isDigit(ch)) {
        end = NativeSqlTenantGuard.identifierEnd(sql, pos);
        stack.peek().add(of(Kind.LITERAL, sql.substring(pos, end)));
      } else if (Character.isLetter(ch) || ch == '_') {
        end = NativeSqlTenantGuard.identifierEnd(sql, pos);
        word(stack, sql.substring(pos, end).toLowerCase(Locale.ROOT));
      } else if (ch == '(') {
        open(stack);
      } else if (ch == ')') {
        close(stack);
      } else if (ch == '?' && end < sql.length() && sql.charAt(end) == '?') {
        // JDBC 中的 ?? 是转义后的 ? 运算符，不是占位符
        stack.peek().add(of(Kind.SYMBOL, "?"));
        end++;
      } else if (ch == '?') {
        stack.peek().add(new SqlNode(Kind.PARAM, "?", params, List.of()));
        params++;
      } else if (!Character.isWhitespace(ch)) {
        stack.peek().add(of(Kind.SYMBOL, String.valueOf(ch)));
      }
      pos = end;
    }
    return root;
  }

  private static void word(final Deque<List<SqlNode>> stack, final String word) {
    final SqlNode node = of(Kind.WORD, word);
    if ("case".equals(word)) {
      open(stack);
      stack.peek().add(node);
    } else if ("end".equals(word) && !stack.peek().isEmpty() && "case".equals(stack.peek().get(0).text())) {
      close(stack);
    } else {
      stack.peek().add(node);
    }
  }

  private static void open(final Deque<List<SqlNode>> stack) {
    final List<SqlNode> children = new ArrayList<>();
    stack.peek().add(new SqlNode(Kind.GROUP, "(", -1, children));
    stack.push(children);
  }

  private static void close(final Deque<List<SqlNode>> stack) {
    if (stack.size() > 1) {
      stack.pop();
    }
  }

  private static String unquote(final String sql, final int start, final int end) {
    final String quote = sql.substring(start, start + 1);
    return sql.substring(start + 1, Math.max(start + 1, end - 1)).replace(quote + quote, quote);
  }
}
