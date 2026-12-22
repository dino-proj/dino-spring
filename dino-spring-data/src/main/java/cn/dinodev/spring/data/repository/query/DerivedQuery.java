// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.TypeVariable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.core.ResolvableType;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.page.Sort;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.sql.builder.SelectSqlBuilder;
import cn.dinodev.sql.builder.WhereClause;

/**
 * 由方法名派生的查询（Spring Data 风格），在创建仓库代理时解析并校验，执行时使用仓库已施加作用域的构建器，
 * 因此租户隔离与逻辑删除同样生效。
 * <ul>
 *   <li>前缀：{@code find/get/query/read/search}（查询）、{@code count}、{@code exists}、{@code delete/remove}
 *       （遵循逻辑删除）；主语可含 {@code Distinct}、{@code First/Top N}；</li>
 *   <li>条件：{@code And/Or}（Or 优先级更低）、{@code Is/Equals/Not}、{@code LessThan(Equal)/GreaterThan(Equal)/
 *       Before/After/Between}、{@code IsNull/IsNotNull}、{@code In/NotIn}、{@code Like/NotLike}（调用方提供模式）、
 *       {@code StartingWith/EndingWith/Containing/NotContaining}（自动转义）、{@code True/False}；
 *       LIKE 类条件的值为 null 或空白时抛出异常，不会被忽略；</li>
 *   <li>排序：{@code OrderBy<属性>Asc|Desc...}，以及 {@link Sort} 参数；分页：{@link PageRequest} 参数，返回
 *       {@link Page} 或 List；</li>
 *   <li>返回：实体、接口投影、DTO，或带 {@code Class<R>} 参数的动态投影；单值 / {@link Optional} / 集合 / {@link Page}；
 *       count 返回 long/int，exists 返回 boolean，delete 返回 int/long/void。单值查询多于一条时抛出
 *       {@link IncorrectResultSizeDataAccessException}。</li>
 * </ul>
 *
 * @author Cody Lu
 * @since 2026-12-18
 */
public final class DerivedQuery implements RepositoryQuery {

  /** 返回值的包装形式。 */
  private enum Wrapper {
    SINGLE, OPTIONAL, LIST, PAGE
  }

  private final Method method;
  private final PartTree tree;
  private final Wrapper wrapper;
  private final Projection projection;
  private final int typeArgIndex;
  private final int pageArgIndex;
  private final int sortArgIndex;
  private final int[] valueArgIndexes;

  private DerivedQuery(final Method method, final Class<?> repositoryInterface, final DinoRepository<?, ?> repo) {
    this.method = method;
    for (Annotation annotation : method.getAnnotations()) {
      if ("Query".equals(annotation.annotationType().getSimpleName())) {
        throw new IllegalArgumentException("@Query is not supported; write a default method using select()");
      }
    }
    this.tree = PartTree.parse(method.getName(), repo.entityMeta());
    int typeIdx = -1;
    int pageIdx = -1;
    int sortIdx = -1;
    final List<Integer> values = new ArrayList<>();
    final Class<?>[] types = method.getParameterTypes();
    for (int i = 0; i < types.length; i++) {
      if (types[i] == Class.class) {
        typeIdx = i;
      } else if (types[i] == PageRequest.class) {
        pageIdx = i;
      } else if (types[i] == Sort.class) {
        sortIdx = i;
      } else {
        values.add(i);
      }
    }
    this.typeArgIndex = typeIdx;
    this.pageArgIndex = pageIdx;
    this.sortArgIndex = sortIdx;
    this.valueArgIndexes = values.stream().mapToInt(Integer::intValue).toArray();
    if (valueArgIndexes.length != tree.parameterCount()) {
      throw new IllegalArgumentException("expects " + tree.parameterCount() + " condition parameter(s) but has "
          + valueArgIndexes.length);
    }
    final ResolvableType returnType = ResolvableType.forMethodReturnType(method, repositoryInterface);
    this.wrapper = wrapperOf(returnType.resolve(Object.class));
    this.projection = resolveProjection(returnType, repo);
    validate();
  }

  /**
   * 解析并校验派生查询方法。
   *
   * @param method 仓库接口中的抽象方法
   * @param repositoryInterface 仓库接口
   * @param repository 仓库实现（提供实体元数据）
   * @return 派生查询
   * @throws IllegalArgumentException 方法名、参数或返回类型不合法
   */
  public static DerivedQuery of(final Method method, final Class<?> repositoryInterface,
      final DinoRepository<?, ?> repository) {
    return new DerivedQuery(method, repositoryInterface, repository);
  }

  private Wrapper wrapperOf(final Class<?> raw) {
    if (tree.kind() != PartTree.Kind.SELECT) {
      return Wrapper.SINGLE;
    }
    if (raw == Page.class) {
      return Wrapper.PAGE;
    }
    if (raw == Optional.class) {
      return Wrapper.OPTIONAL;
    }
    return Iterable.class.isAssignableFrom(raw) ? Wrapper.LIST : Wrapper.SINGLE;
  }

  private Projection resolveProjection(final ResolvableType returnType, final DinoRepository<?, ?> repo) {
    if (tree.kind() != PartTree.Kind.SELECT) {
      return null;
    }
    final ResolvableType element = wrapper == Wrapper.SINGLE ? returnType : returnType.getGeneric(0);
    // 只有方法自身声明的类型变量（<R> List<R> findBy...(Class<R> type)）才是动态投影；
    // 仓库泛型（如 CategoryRepository<E>）上的类型变量按具体子接口解析
    final boolean methodTypeVariable = element.getType() instanceof TypeVariable<?> variable
        && variable.getGenericDeclaration() instanceof Method;
    if (methodTypeVariable || element.resolve() == null) {
      if (typeArgIndex < 0) {
        throw new IllegalArgumentException("generic result type requires a Class<R> parameter");
      }
      return null;
    }
    return Projection.of(element.resolve(), repo.entityMeta());
  }

  private void validate() {
    final Class<?> ret = method.getReturnType();
    switch (tree.kind()) {
      case COUNT -> require(ret == long.class || ret == Long.class || ret == int.class || ret == Integer.class,
          "count query must return long or int");
      case EXISTS -> require(ret == boolean.class || ret == Boolean.class, "exists query must return boolean");
      case DELETE -> require(ret == void.class || ret == int.class || ret == Integer.class || ret == long.class
          || ret == Long.class, "delete query must return void, int or long");
      default -> {
        require(wrapper != Wrapper.PAGE || pageArgIndex >= 0, "Page result requires a PageRequest parameter");
        require(tree.limit() == 0 || pageArgIndex < 0, "First/Top cannot be combined with PageRequest");
      }
    }
  }

  private static void require(final boolean condition, final String message) {
    if (!condition) {
      throw new IllegalArgumentException(message);
    }
  }

  /**
   * 执行查询。
   *
   * @param repository 仓库实现
   * @param args 方法参数
   * @return 结果
   */
  @Override
  public Object execute(final DinoRepository<?, ?> repository, final Object[] args) {
    final Object[] actual = args == null ? new Object[0] : args;
    return switch (tree.kind()) {
      case COUNT -> number(repository.count(where(repository, repository.select(), actual)));
      case EXISTS -> repository.exists(where(repository, repository.select(), actual));
      case DELETE -> number(repository.deleteWhere(group -> where(repository, group, actual)));
      default -> select(repository, actual);
    };
  }

  /**
   * 按声明的返回类型装箱（避免三元表达式的数值提升把 int 变成 Long）。
   */
  private Object number(final long value) {
    final Class<?> ret = method.getReturnType();
    if (ret == void.class) {
      return null;
    }
    return ret == int.class || ret == Integer.class ? (Object) Math.toIntExact(value) : (Object) value;
  }

  private Object select(final DinoRepository<?, ?> repository, final Object[] args) {
    final Projection target = typeArgIndex >= 0 && projection == null
        ? Projection.of((Class<?>) args[typeArgIndex], repository.entityMeta())
        : projection;
    final SelectSqlBuilder sql = repository.select();
    if (tree.distinct()) {
      sql.distinct();
    }
    for (String property : target.properties()) {
      sql.column(repository.column(property));
    }
    where(repository, sql, args);
    applyOrders(repository, sql, args);
    final PageRequest page = pageArgIndex >= 0 ? (PageRequest) args[pageArgIndex] : null;
    if (wrapper == Wrapper.PAGE) {
      return repository.page(sql, page).map(target::convert);
    }
    applyLimit(repository, sql, page);
    return wrap(repository.list(sql), target);
  }

  private void applyOrders(final DinoRepository<?, ?> repository, final SelectSqlBuilder sql, final Object[] args) {
    for (PartTree.Order order : tree.orders()) {
      sql.orderBy(repository.column(order.property()), order.ascending());
    }
    final Sort sort = sortArgIndex >= 0 ? (Sort) args[sortArgIndex] : null;
    if (sort != null) {
      for (Sort.Order order : sort.getOrders()) {
        sql.orderBy(repository.column(order.property()), order.ascending());
      }
    }
  }

  private void applyLimit(final DinoRepository<?, ?> repository, final SelectSqlBuilder sql, final PageRequest page) {
    if (page != null) {
      for (Sort.Order order : page.getSort().getOrders()) {
        sql.orderBy(repository.column(order.property()), order.ascending());
      }
      sql.limit(page.getPageSize(), page.getOffset());
    } else if (tree.limit() > 0) {
      sql.limit(tree.limit());
    } else if (wrapper != Wrapper.LIST) {
      sql.limit(2);
    }
  }

  private Object wrap(final List<?> rows, final Projection target) {
    if (wrapper == Wrapper.LIST) {
      final List<Object> result = new ArrayList<>(rows.size());
      rows.forEach(row -> result.add(target.convert(row)));
      return Collection.class.isAssignableFrom(method.getReturnType())
          && !List.class.isAssignableFrom(method.getReturnType()) ? new java.util.LinkedHashSet<>(result) : result;
    }
    if (rows.size() > 1 && tree.limit() == 0) {
      throw new IncorrectResultSizeDataAccessException(method.getName() + " returned more than one result", 1,
          rows.size());
    }
    final Object value = rows.isEmpty() ? null : target.convert(rows.get(0));
    return wrapper == Wrapper.OPTIONAL ? Optional.ofNullable(value) : value;
  }

  private <W extends WhereClause<?>> W where(final DinoRepository<?, ?> repository, final W where,
      final Object[] args) {
    final List<List<Part>> branches = tree.branches();
    final int[] cursor = { 0 };
    if (branches.size() == 1) {
      applyBranch(repository, where, branches.get(0), args, cursor);
    } else if (branches.size() > 1) {
      where.anyOf(group -> branches.forEach(
          branch -> group.allOf(inner -> applyBranch(repository, inner, branch, args, cursor))));
    }
    return where;
  }

  private void applyBranch(final DinoRepository<?, ?> repository, final WhereClause<?> where, final List<Part> parts,
      final Object[] args, final int[] cursor) {
    for (Part part : parts) {
      final Object[] values = new Object[part.type().arity()];
      for (int i = 0; i < values.length; i++) {
        values[i] = args[valueArgIndexes[cursor[0]]];
        cursor[0]++;
      }
      part.apply(where, repository.column(part.property()), values);
    }
  }

  @Override
  public String toString() {
    return "DerivedQuery[" + method.getName() + "]";
  }
}
