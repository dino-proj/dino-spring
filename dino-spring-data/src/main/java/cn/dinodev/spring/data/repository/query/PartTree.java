// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.beans.Introspector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cn.dinodev.spring.data.meta.EntityMeta;

/**
 * 解析派生查询方法名：{@code <动词>[Distinct][First|Top N][...]By<条件>[OrderBy<属性>Asc|Desc...]}。
 * 条件之间用 {@code And} / {@code Or} 连接，{@code Or} 的优先级低于 {@code And}。属性名对照实体元数据校验。
 */
record PartTree(PartTree.Kind kind, boolean distinct, int limit, List<List<Part>> branches,
    List<PartTree.Order> orders) {

  private static final Pattern PREFIX = Pattern.compile("^(find|get|query|read|search|count|exists|delete|remove)"
      + "(?=$|[A-Z])");
  private static final Pattern LIMIT_PATTERN = Pattern.compile("(?:^|(?<=[a-z0-9]))(?:First|Top)(\\d*)(?=[A-Z]|$)");
  private static final Pattern DISTINCT = Pattern.compile("(?:^|(?<=[a-z0-9]))Distinct(?=[A-Z]|$)");
  private static final Pattern OR = Pattern.compile("(?<=.)Or(?=[A-Z])");
  private static final Pattern AND = Pattern.compile("(?<=.)And(?=[A-Z])");
  private static final Pattern ORDER_SPLIT = Pattern.compile("(?<=Asc|Desc)(?=[A-Z])");
  private static final List<String> KEYWORDS_BY_LENGTH = keywordsByLength();

  /** 查询种类。 */
  enum Kind {
    SELECT, COUNT, EXISTS, DELETE
  }

  /**
   * 排序项。
   *
   * @param property 属性名
   * @param ascending 是否升序
   */
  record Order(String property, boolean ascending) {
  }

  static PartTree parse(final String methodName, final EntityMeta meta) {
    final Matcher prefix = PREFIX.matcher(methodName);
    if (!prefix.find()) {
      throw new IllegalArgumentException("method name must start with find/get/query/read/search/count/exists/"
          + "delete/remove");
    }
    final Kind kind = kindOf(prefix.group(1));
    final String rest = methodName.substring(prefix.end());
    final int orderIdx = indexOfKeyword(rest, "OrderBy", 0);
    final int byIdx = indexOfBy(rest, orderIdx);
    final int bodyEnd = orderIdx >= 0 ? orderIdx : rest.length();
    final String predicate = byIdx < 0 ? "" : rest.substring(byIdx + 2, bodyEnd);
    if (kind == Kind.DELETE && predicate.isEmpty()) {
      throw new IllegalArgumentException("deleteBy requires at least one condition");
    }
    final List<Order> orders = orderIdx < 0 ? List.of() : parseOrders(rest.substring(orderIdx + 7), meta);
    final String subject = rest.substring(0, byIdx >= 0 ? byIdx : bodyEnd);
    return new PartTree(kind, DISTINCT.matcher(subject).find(), parseLimit(subject), parseBranches(predicate, meta),
        orders);
  }

  private static Kind kindOf(final String verb) {
    return switch (verb) {
      case "count" -> Kind.COUNT;
      case "exists" -> Kind.EXISTS;
      case "delete", "remove" -> Kind.DELETE;
      default -> Kind.SELECT;
    };
  }

  private static int indexOfKeyword(final String text, final String keyword, final int from) {
    int idx = text.indexOf(keyword, from);
    while (idx >= 0) {
      final int end = idx + keyword.length();
      if (end < text.length() && Character.isUpperCase(text.charAt(end))) {
        return idx;
      }
      idx = text.indexOf(keyword, idx + 1);
    }
    return -1;
  }

  private static int indexOfBy(final String text, final int orderIdx) {
    int idx = indexOfKeyword(text, "By", 0);
    while (idx >= 0 && orderIdx >= 0 && idx == orderIdx + 5) {
      idx = indexOfKeyword(text, "By", idx + 1);
    }
    return orderIdx >= 0 && idx > orderIdx ? -1 : idx;
  }

  private static int parseLimit(final String subject) {
    final Matcher matcher = LIMIT_PATTERN.matcher(subject);
    if (!matcher.find()) {
      return 0;
    }
    return matcher.group(1).isEmpty() ? 1 : Integer.parseInt(matcher.group(1));
  }

  private static List<List<Part>> parseBranches(final String predicate, final EntityMeta meta) {
    if (predicate.isEmpty()) {
      return List.of();
    }
    final List<List<Part>> branches = new ArrayList<>();
    for (String branch : OR.split(predicate)) {
      final List<Part> parts = new ArrayList<>();
      for (String part : AND.split(branch)) {
        parts.add(parsePart(part, meta));
      }
      branches.add(List.copyOf(parts));
    }
    return List.copyOf(branches);
  }

  private static Part parsePart(final String text, final EntityMeta meta) {
    for (String keyword : KEYWORDS_BY_LENGTH) {
      if (text.length() > keyword.length() && text.endsWith(keyword)) {
        final String property = property(text.substring(0, text.length() - keyword.length()));
        if (meta.findColumn(property).isPresent()) {
          return new Part(property, typeOf(keyword));
        }
      }
    }
    final String property = property(text);
    if (meta.findColumn(property).isEmpty()) {
      throw new IllegalArgumentException("unknown property '" + property + "' in condition '" + text + "' of "
          + meta.getDomainClass().getSimpleName());
    }
    return new Part(property, PartType.SIMPLE);
  }

  private static List<Order> parseOrders(final String text, final EntityMeta meta) {
    final List<Order> orders = new ArrayList<>();
    for (String item : ORDER_SPLIT.split(text)) {
      final boolean desc = item.endsWith("Desc");
      final String name = desc ? item.substring(0, item.length() - 4)
          : item.endsWith("Asc") ? item.substring(0, item.length() - 3) : item;
      final String property = property(name);
      if (meta.findColumn(property).isEmpty()) {
        throw new IllegalArgumentException("unknown property '" + property + "' in OrderBy of "
            + meta.getDomainClass().getSimpleName());
      }
      orders.add(new Order(property, !desc));
    }
    return List.copyOf(orders);
  }

  private static String property(final String name) {
    return Introspector.decapitalize(name);
  }

  private static PartType typeOf(final String keyword) {
    for (PartType type : PartType.values()) {
      if (type.keywords().contains(keyword)) {
        return type;
      }
    }
    throw new IllegalStateException(keyword);
  }

  private static List<String> keywordsByLength() {
    final List<String> all = new ArrayList<>();
    for (PartType type : PartType.values()) {
      all.addAll(type.keywords());
    }
    all.sort(Comparator.comparingInt(String::length).reversed());
    return List.copyOf(all);
  }

  int parameterCount() {
    int count = 0;
    for (List<Part> branch : branches) {
      for (Part part : branch) {
        count += part.type().arity();
      }
    }
    return count;
  }
}
