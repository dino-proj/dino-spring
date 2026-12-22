// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.ResolvableType;
import org.springframework.util.ClassUtils;

import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NativeParams;
import cn.dinodev.spring.data.repository.NativeQuery;

/**
 * {@link NativeQuery} 标注方法的执行器：启动时解析参数与返回类型，执行时经 {@link DinoRepository#nativeQuery} 等受限入口运行。
 *
 * @author Cody Lu
 */
public final class NativeQueryMethod implements RepositoryQuery {

  private static final Pattern PLACEHOLDER = Pattern.compile("(?<![:\\w]):([A-Za-z_]\\w*)");

  private static final Pattern MODIFYING = Pattern.compile("^\\s*(INSERT|UPDATE|DELETE|MERGE)\\b",
      Pattern.CASE_INSENSITIVE);

  private static final Pattern RETURNING = Pattern.compile("\\bRETURNING\\b", Pattern.CASE_INSENSITIVE);

  /** 执行方式。 */
  private enum Kind {
    LIST, OPTIONAL, SINGLE, UPDATE
  }

  private final String sql;
  private final String[] names;
  private final Class<?>[] types;
  private final Kind kind;
  private final Class<?> elementType;
  private final Class<?> returnType;

  private NativeQueryMethod(final Method method, final Class<?> repositoryInterface, final NativeQuery annotation) {
    this.sql = annotation.value();
    if (sql.isBlank()) {
      throw new IllegalArgumentException("@NativeQuery SQL is blank");
    }
    final Parameter[] parameters = method.getParameters();
    this.names = new String[parameters.length];
    this.types = new Class<?>[parameters.length];
    for (int i = 0; i < parameters.length; i++) {
      if (!parameters[i].isNamePresent()) {
        throw new IllegalArgumentException("parameter names are not available; compile with -parameters");
      }
      names[i] = parameters[i].getName();
      types[i] = parameters[i].getType();
    }
    validatePlaceholders();

    final ResolvableType type = ResolvableType.forMethodReturnType(method, repositoryInterface);
    this.returnType = type.resolve(Object.class);
    // INSERT / UPDATE / DELETE ... RETURNING 返回结果行，按查询执行
    final boolean modifying = annotation.modifying()
        || MODIFYING.matcher(sql).find() && !RETURNING.matcher(stripLiterals(sql)).find();
    if (modifying) {
      final Class<?> boxed = ClassUtils.resolvePrimitiveIfNecessary(returnType);
      if (returnType != void.class && boxed != Integer.class && boxed != Long.class) {
        throw new IllegalArgumentException("modifying @NativeQuery must return int, long or void");
      }
      this.kind = Kind.UPDATE;
      this.elementType = Object.class;
    } else if (returnType == void.class) {
      throw new IllegalArgumentException("query @NativeQuery must not return void");
    } else if (List.class.equals(returnType) || Collection.class.equals(returnType)) {
      this.kind = Kind.LIST;
      this.elementType = element(type);
    } else if (Optional.class.equals(returnType)) {
      this.kind = Kind.OPTIONAL;
      this.elementType = element(type);
    } else {
      this.kind = Kind.SINGLE;
      this.elementType = ClassUtils.resolvePrimitiveIfNecessary(returnType);
    }
  }

  /**
   * 解析方法；不合法时抛 {@link IllegalArgumentException}。
   *
   * @param method 仓库方法
   * @param repositoryInterface 仓库接口
   * @return 执行器
   */
  public static NativeQueryMethod of(final Method method, final Class<?> repositoryInterface) {
    return new NativeQueryMethod(method, repositoryInterface, method.getAnnotation(NativeQuery.class));
  }

  private static Class<?> element(final ResolvableType type) {
    final Class<?> element = type.getGeneric(0).resolve();
    if (element == null) {
      throw new IllegalArgumentException("cannot resolve element type of " + type);
    }
    return element;
  }

  private void validatePlaceholders() {
    final Set<String> used = placeholders(sql);
    final Set<String> declared = new LinkedHashSet<>(List.of(names));
    final List<String> missing = new ArrayList<>(used);
    missing.removeAll(declared);
    final List<String> unused = new ArrayList<>(declared);
    unused.removeAll(used);
    if (!missing.isEmpty() || !unused.isEmpty()) {
      throw new IllegalArgumentException("placeholders and parameters do not match, no parameter for " + missing
          + ", unused parameters " + unused);
    }
  }

  /** SQL 中的命名占位符（忽略字符串字面量、注释与 {@code ::} 类型转换）。 */
  private static String stripLiterals(final String sql) {
    return sql.replaceAll("'(?:[^']|'')*'", "''").replaceAll("--[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "");
  }

  static Set<String> placeholders(final String sql) {
    final String stripped = stripLiterals(sql);
    final Set<String> result = new LinkedHashSet<>();
    final Matcher matcher = PLACEHOLDER.matcher(stripped);
    while (matcher.find()) {
      result.add(matcher.group(1));
    }
    return result;
  }

  @Override
  public Object execute(final DinoRepository<?, ?> repository, final Object[] args) {
    final Map<String, Object> params = new LinkedHashMap<>();
    for (int i = 0; i < names.length; i++) {
      final Object value = args[i];
      params.put(names[i], value == null ? typedNull(types[i]) : value);
    }
    return switch (kind) {
      case UPDATE -> {
        final int rows = repository.nativeUpdate(sql, params);
        yield returnType == void.class ? null
            : ClassUtils.resolvePrimitiveIfNecessary(returnType) == Long.class ? (Object) (long) rows : rows;
      }
      case LIST -> repository.nativeQuery(sql, params, elementType);
      case OPTIONAL -> repository.nativeQueryOne(sql, params, elementType);
      case SINGLE -> {
        final Object value = repository.nativeQueryOne(sql, params, elementType).orElse(null);
        if (value == null && returnType.isPrimitive()) {
          throw new org.springframework.dao.EmptyResultDataAccessException(
              "@NativeQuery returned no value for primitive " + returnType, 1);
        }
        yield value;
      }
    };
  }

  private static Object typedNull(final Class<?> type) {
    try {
      return NativeParams.typed(null, type);
    } catch (IllegalArgumentException e) {
      // 枚举、UUID 等无法推断 SQL 类型时按普通 null 绑定（与 nativeQuery 传入 null 相同）
      return null;
    }
  }

  @Override
  public String toString() {
    return "@NativeQuery(" + sql.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ") + ")";
  }
}
