// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import cn.dinodev.spring.data.meta.EntityMeta;

/**
 * 逐个查询块检查表引用是否受租户限制，规则见 {@link ScopedSqlGuard}。
 */
final class SqlScopeScanner {

  private static final Set<String> SET_OPERATORS = Set.of("union", "intersect", "except", "minus");
  private static final Set<String> QUERY_START = Set.of("select", "with", "table", "update", "delete", "insert");
  private static final Set<String> CLAUSES = Set.of("where", "group", "having", "order", "limit", "offset", "fetch",
      "window", "for", "set", "returning", "lock");
  private static final Set<String> JOIN_WORDS = Set.of("join", "straight_join", "left", "right", "full", "inner",
      "cross", "natural", "outer");
  private static final Set<String> NOT_ALIAS = Set.of("on", "using", "use", "force", "ignore", "partition",
      "tablesample");

  private final ScopedSqlGuard.TableRule rule;

  SqlScopeScanner(final ScopedSqlGuard.TableRule rule) {
    this.rule = rule;
  }

  void query(final List<SqlNode> nodes) {
    query(nodes, Set.of(), Set.of());
  }

  /**
   * @param nodes 查询节点
   * @param ctes 可见的 CTE 名称
   * @param outer 外层查询中已受限的别名
   */
  private void query(final List<SqlNode> nodes, final Set<String> ctes, final Set<String> outer) {
    final Set<String> visible = new HashSet<>(ctes);
    int start = "with".equals(word(nodes, 0)) ? withClause(nodes, visible, outer) : 0;
    for (int i = start; i <= nodes.size(); i++) {
      if (i == nodes.size() || SET_OPERATORS.contains(word(nodes, i))) {
        new Block(nodes.subList(start, i), visible, outer).check();
        start = i + 1;
      }
    }
  }

  /** 检查各 CTE 并登记名称，返回主查询的起始位置。非递归 CTE 的同名表在自身内部仍指向真实的表。 */
  private int withClause(final List<SqlNode> nodes, final Set<String> visible, final Set<String> outer) {
    int pos = 1;
    final boolean recursive = "recursive".equals(word(nodes, pos));
    if (recursive) {
      pos++;
    }
    final List<List<SqlNode>> bodies = new ArrayList<>();
    while (pos < nodes.size() && nodes.get(pos).isIdentifier()) {
      final String name = nodes.get(pos).text();
      while (pos < nodes.size() && !"as".equals(word(nodes, pos))) {
        pos++;
      }
      while (pos < nodes.size() && nodes.get(pos).kind() != SqlNode.Kind.GROUP) {
        pos++;
      }
      if (pos < nodes.size()) {
        if (recursive) {
          bodies.add(nodes.get(pos).children());
        } else {
          query(nodes.get(pos).children(), visible, outer);
        }
        pos++;
      }
      visible.add(name);
      if (pos >= nodes.size() || !nodes.get(pos).isSymbol(',')) {
        break;
      }
      pos++;
    }
    bodies.forEach(body -> query(body, visible, outer));
    return pos;
  }

  /** 进入嵌套分组中的子查询。 */
  private void nested(final List<SqlNode> nodes, final Set<String> ctes, final Set<String> scoped) {
    for (SqlNode node : nodes) {
      if (node.kind() == SqlNode.Kind.GROUP) {
        if (isQuery(node.children())) {
          query(node.children(), ctes, scoped);
        } else {
          nested(node.children(), ctes, scoped);
        }
      }
    }
  }

  private static boolean isQuery(final List<SqlNode> nodes) {
    if (QUERY_START.contains(word(nodes, 0))) {
      return true;
    }
    for (int i = 0; i < nodes.size(); i++) {
      if (SET_OPERATORS.contains(word(nodes, i))) {
        return true;
      }
    }
    return false;
  }

  /** 指定位置的关键字（小写）；不是未加引号的单词、或是限定名的一部分时返回空字符串。 */
  private static String word(final List<SqlNode> nodes, final int pos) {
    if (pos < 0 || pos >= nodes.size() || nodes.get(pos).kind() != SqlNode.Kind.WORD
        || pos > 0 && nodes.get(pos - 1).isSymbol('.')) {
      return "";
    }
    return nodes.get(pos).text();
  }

  private static boolean isGroup(final List<SqlNode> nodes, final int pos) {
    return pos < nodes.size() && nodes.get(pos).kind() == SqlNode.Kind.GROUP;
  }

  /** 表引用：rowTenant 表示需要行级租户条件。 */
  private record Ref(String table, String alias, boolean rowTenant) {
  }

  /** 尚未遇到 ON 的连接：firstRef 为被连接表在引用列表中的起始位置。 */
  private record Join(String type, int firstRef) {
  }

  /** 等值条件：target 的租户等于 source 的租户（source 为 null 表示等于当前租户）。 */
  private record Link(String target, @Nullable String source) {
  }

  /** 一个查询块（单个 SELECT / UPDATE / DELETE）。 */
  private final class Block {

    private final List<SqlNode> body;
    private final Set<String> ctes;
    private final Set<String> outer;
    private final List<Ref> refs = new ArrayList<>();
    private final Deque<Join> joins = new ArrayDeque<>();
    private final List<Link> links = new ArrayList<>();
    private final List<Runnable> conditions = new ArrayList<>();

    Block(final List<SqlNode> body, final Set<String> ctes, final Set<String> outer) {
      this.body = body;
      this.ctes = ctes;
      this.outer = outer;
    }

    void check() {
      final String first = word(body, 0);
      if ("update".equals(first) || "table".equals(first)) {
        scan(body, tableRef(body, 1), true);
      } else {
        scan(body, 0, false);
      }
      // 未限定的 tenant_id 需要知道全部表引用后才能确定归属
      conditions.forEach(Runnable::run);
      final Set<String> scoped = scopedAliases();
      for (Ref ref : refs) {
        if (ref.rowTenant() && !scoped.contains(ref.alias())) {
          throw ScopedSqlGuard.TableRule.unscoped(ref.table());
        }
      }
      nested(body, ctes, scoped);
    }

    private void scan(final List<SqlNode> nodes, final int start, final boolean fromClause) {
      boolean inFrom = fromClause;
      String joinType = "";
      int pos = start;
      while (pos < nodes.size()) {
        final String word = word(nodes, pos);
        if (inFrom && nodes.get(pos).isSymbol(',')) {
          pos = tableRef(nodes, pos + 1);
        } else if ("from".equals(word) && !isDistinctFrom(nodes, pos) || "using".equals(word) && !isGroup(nodes, pos + 1)) {
          pos = tableRef(nodes, pos + 1);
          inFrom = true;
        } else if ("using".equals(word)) {
          joins.poll();
          pos++;
        } else if ("join".equals(word) || "straight_join".equals(word)) {
          if (!"cross".equals(joinType) && !"natural".equals(joinType)) {
            joins.push(new Join(joinType, refs.size()));
          }
          joinType = "";
          pos = tableRef(nodes, pos + 1);
        } else if (JOIN_WORDS.contains(word)) {
          joinType = "outer".equals(word) || "natural".equals(joinType) ? joinType : word;
          pos++;
        } else if ("on".equals(word) && inFrom && !isUpsert(nodes, pos)) {
          final int end = conditionEnd(nodes, pos + 1, true);
          onCondition(nodes.subList(pos + 1, end));
          pos = end;
        } else if ("where".equals(word)) {
          final int end = conditionEnd(nodes, pos + 1, false);
          final List<SqlNode> condition = nodes.subList(pos + 1, end);
          conditions.add(() -> collect(condition, null));
          inFrom = false;
          pos = end;
        } else {
          inFrom &= !CLAUSES.contains(word);
          pos++;
        }
      }
    }

    private boolean isDistinctFrom(final List<SqlNode> nodes, final int pos) {
      return "distinct".equals(word(nodes, pos - 1)) && Set.of("is", "not").contains(word(nodes, pos - 2));
    }

    private boolean isUpsert(final List<SqlNode> nodes, final int pos) {
      return Set.of("conflict", "duplicate").contains(word(nodes, pos + 1));
    }

    /** WHERE / ON 条件的结束位置；LEFT(...) / RIGHT(...) 是函数而不是连接。 */
    private int conditionEnd(final List<SqlNode> nodes, final int start, final boolean onClause) {
      int pos = start;
      while (pos < nodes.size()) {
        final String word = word(nodes, pos);
        if (CLAUSES.contains(word) || onClause && (nodes.get(pos).isSymbol(',') || "on".equals(word)
            || JOIN_WORDS.contains(word) && ("join".equals(word) || !isGroup(nodes, pos + 1)))) {
          return pos;
        }
        pos++;
      }
      return pos;
    }

    /** 外连接的 ON 不过滤保留侧的行，因此只约束另一侧的表。 */
    private void onCondition(final List<SqlNode> condition) {
      final Join join = joins.poll();
      final String type = join == null ? "" : join.type();
      final int first = join == null ? 0 : join.firstRef();
      final Set<String> restricted = switch (type) {
        case "left" -> aliases(refs.subList(first, refs.size()));
        case "right" -> aliases(refs.subList(0, first));
        case "full" -> Set.of();
        default -> null;
      };
      conditions.add(() -> collect(condition, restricted));
    }

    private Set<String> aliases(final List<Ref> list) {
      final Set<String> names = new HashSet<>();
      list.forEach(ref -> names.add(ref.alias()));
      return names;
    }

    /** 解析一个表引用（表名、函数、子查询或括号内的连接），返回其后的位置。 */
    private int tableRef(final List<SqlNode> nodes, final int start) {
      int pos = start;
      while (Set.of("only", "lateral").contains(word(nodes, pos))) {
        pos++;
      }
      if (pos >= nodes.size()) {
        return pos;
      }
      if (isGroup(nodes, pos)) {
        final List<SqlNode> children = nodes.get(pos).children();
        if (!isQuery(children)) {
          scan(children, tableRef(children, 0), true);
        }
        return alias(nodes, pos + 1, null, "", false);
      }
      if (!nodes.get(pos).isIdentifier()) {
        return pos + 1;
      }
      String schema = null;
      String table = nodes.get(pos).text();
      while (pos + 2 < nodes.size() && nodes.get(pos + 1).isSymbol('.') && nodes.get(pos + 2).isIdentifier()) {
        schema = table;
        pos += 2;
        table = nodes.get(pos).text();
      }
      final boolean function = isGroup(nodes, pos + 1);
      final boolean cte = schema == null && ctes.contains(table);
      return alias(nodes, function ? pos + 2 : pos + 1, table, table,
          !function && !cte && rule.needsRowScope(schema, table));
    }

    private int alias(final List<SqlNode> nodes, final int start, @Nullable final String table, final String fallback,
        final boolean rowTenant) {
      int pos = start;
      final boolean explicit = "as".equals(word(nodes, pos));
      if (explicit) {
        pos++;
      }
      String alias = fallback;
      if (pos < nodes.size() && nodes.get(pos).isIdentifier() && (explicit || !isReserved(word(nodes, pos)))) {
        alias = nodes.get(pos).text();
        pos++;
      }
      refs.add(new Ref(table == null ? alias : table, alias, rowTenant));
      return pos;
    }

    private boolean isReserved(final String word) {
      return CLAUSES.contains(word) || JOIN_WORDS.contains(word) || NOT_ALIAS.contains(word);
    }

    /** 收集顶层 AND 条件中的租户等值条件；restricted 为条件能够过滤的别名，null 表示全部。 */
    private void collect(final List<SqlNode> condition, @Nullable final Set<String> restricted) {
      for (int i = 0; i < condition.size(); i++) {
        if (Set.of("or", "xor").contains(word(condition, i))) {
          return;
        }
      }
      int start = 0;
      for (int i = 0; i <= condition.size(); i++) {
        if (i == condition.size() || "and".equals(word(condition, i))) {
          final List<SqlNode> term = condition.subList(start, i);
          if (term.size() == 1 && isGroup(term, 0) && !"case".equals(word(term.get(0).children(), 0))) {
            collect(term.get(0).children(), restricted);
          } else {
            equality(term, restricted);
          }
          start = i + 1;
        }
      }
    }

    private void equality(final List<SqlNode> term, @Nullable final Set<String> restricted) {
      int split = 0;
      while (split < term.size() && !term.get(split).isSymbol('=')) {
        split++;
      }
      if (split >= term.size()) {
        return;
      }
      final List<SqlNode> left = term.subList(0, split);
      final List<SqlNode> right = term.subList(split + 1, term.size());
      link(left, right, restricted);
      link(right, left, restricted);
    }

    private void link(final List<SqlNode> column, final List<SqlNode> value, @Nullable final Set<String> restricted) {
      final String target = tenantColumnOwner(column);
      if (target == null || restricted != null && !restricted.contains(target)) {
        return;
      }
      final String source = tenantColumnOwner(value);
      if (source != null) {
        links.add(new Link(target, source));
      } else if (value.size() == 1 && rule.isCurrentTenant(value.get(0))) {
        links.add(new Link(target, null));
      }
    }

    /** {@code [别名.]tenant_id} 所属的别名；不是租户列、或未限定且无法唯一确定时返回 null。 */
    @Nullable
    private String tenantColumnOwner(final List<SqlNode> column) {
      final int last = column.size() - 1;
      if (last < 0 || !column.get(last).isIdentifier() || !EntityMeta.TENANT_COLUMN.equals(column.get(last).text())) {
        return null;
      }
      if (last == 0) {
        final List<Ref> tenants = refs.stream().filter(Ref::rowTenant).toList();
        return tenants.size() == 1 ? tenants.get(0).alias() : null;
      }
      for (int i = 0; i < last; i++) {
        if (i % 2 == 0 ? !column.get(i).isIdentifier() : !column.get(i).isSymbol('.')) {
          return null;
        }
      }
      return last % 2 == 0 ? column.get(last - 2).text() : null;
    }

    private Set<String> scopedAliases() {
      final Set<String> own = aliases(refs);
      final Set<String> scoped = new HashSet<>(outer);
      scoped.removeAll(own);
      boolean changed = true;
      while (changed) {
        changed = false;
        for (Link link : links) {
          if (own.contains(link.target()) && (link.source() == null || scoped.contains(link.source()))) {
            changed |= scoped.add(link.target());
          }
        }
      }
      return scoped;
    }
  }
}
