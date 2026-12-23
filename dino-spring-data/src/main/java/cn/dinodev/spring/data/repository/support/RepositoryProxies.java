// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.ResolvableType;

import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NativeQuery;
import cn.dinodev.spring.data.repository.query.DerivedQuery;
import cn.dinodev.spring.data.repository.query.NativeQueryMethod;
import cn.dinodev.spring.data.repository.query.RepositoryQuery;

/**
 * 为仓库接口创建 JDK 动态代理：default 方法按接口实现调用，{@link DinoRepository} 的方法委托给
 * {@link SimpleDinoRepository}，标注 {@link NativeQuery} 的抽象方法执行声明的原生 SQL，其他抽象方法按方法名解析为派生查询（见 {@link DerivedQuery}）。
 * 方法名、参数或返回类型不合法时在创建代理（应用启动）时报错；不支持 {@code @Query}。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class RepositoryProxies {

  private RepositoryProxies() {
  }

  /**
   * 创建仓库代理。
   *
   * @param <R> 仓库接口类型
   * @param repositoryInterface 仓库接口
   * @param ctx 基础设施
   * @return 仓库代理
   */
  public static <R extends DinoRepository<?, ?>> R create(final Class<R> repositoryInterface,
      final RepositoryContext ctx) {
    return create(repositoryInterface, null, ctx);
  }

  /**
   * 创建仓库代理，仓库以实体基类声明时需指定实际的实体。
   *
   * @param <R> 仓库接口类型
   * @param repositoryInterface 仓库接口
   * @param entityClass 实际的实体，为 null 时使用仓库声明的实体类型
   * @param ctx 基础设施
   * @return 仓库代理
   */
  @SuppressWarnings("unchecked")
  public static <R extends DinoRepository<?, ?>> R create(final Class<R> repositoryInterface,
      final Class<?> entityClass, final RepositoryContext ctx) {
    if (!repositoryInterface.isInterface() || !DinoRepository.class.isAssignableFrom(repositoryInterface)) {
      throw new IllegalArgumentException(repositoryInterface.getName() + " is not a DinoRepository interface");
    }
    final ResolvableType[] generics = ResolvableType.forClass(repositoryInterface).as(DinoRepository.class)
        .getGenerics();
    final Class<?> declared = generics[0].resolve();
    final Class<?> entity = entityClass == null ? declared : entityClass;
    final Class<?> key = generics[1].resolve(Object.class);
    if (entity == null) {
      throw new IllegalStateException("Cannot resolve entity type of " + repositoryInterface.getName());
    }
    if (Modifier.isAbstract(entity.getModifiers())) {
      return (R) Proxy.newProxyInstance(repositoryInterface.getClassLoader(), new Class<?>[] { repositoryInterface },
          new UnboundHandler(repositoryInterface, entity));
    }
    final SimpleDinoRepository<?, ?> target = newTarget(entity, key, ctx);
    final Map<Method, RepositoryQuery> queries = derivedQueries(repositoryInterface, target);
    return (R) Proxy.newProxyInstance(repositoryInterface.getClassLoader(), new Class<?>[] { repositoryInterface },
        new Handler(repositoryInterface, target, queries));
  }

  /**
   * 仓库是否已绑定到具体实体；仓库以实体基类声明而应用没有定义对应实体时为 false，此时调用任何方法都会抛异常。
   *
   * @param repository 仓库
   * @return 是否可用
   */
  public static boolean isBound(final DinoRepository<?, ?> repository) {
    return !Proxy.isProxyClass(repository.getClass())
        || !(Proxy.getInvocationHandler(repository) instanceof UnboundHandler);
  }

  private static <T, K> SimpleDinoRepository<T, K> newTarget(final Class<T> entity, final Class<K> key,
      final RepositoryContext ctx) {
    return new SimpleDinoRepository<>(entity, key, ctx);
  }

  private static Map<Method, RepositoryQuery> derivedQueries(final Class<?> repositoryInterface,
      final SimpleDinoRepository<?, ?> target) {
    final Map<Method, RepositoryQuery> queries = new HashMap<>();
    final List<String> invalid = new ArrayList<>();
    for (Method m : repositoryInterface.getMethods()) {
      if (!Modifier.isAbstract(m.getModifiers()) || m.isDefault()
          || m.getDeclaringClass().isAssignableFrom(DinoRepository.class)) {
        continue;
      }
      try {
        queries.put(m, m.isAnnotationPresent(NativeQuery.class) ? NativeQueryMethod.of(m, repositoryInterface)
            : DerivedQuery.of(m, repositoryInterface, target));
      } catch (IllegalArgumentException e) {
        invalid.add(m.getDeclaringClass().getSimpleName() + "." + m.getName() + ": " + e.getMessage());
      }
    }
    if (!invalid.isEmpty()) {
      throw new IllegalStateException("Repository " + repositoryInterface.getName()
          + " declares invalid query methods (derived query names or @NativeQuery; write complex queries as default "
          + "methods using select()/update()/...): " + invalid);
    }
    return Map.copyOf(queries);
  }

  /** 应用没有定义实体的仓库：保持可注入（不使用该模块的应用不受影响），使用时给出明确提示。 */
  private record UnboundHandler(Class<?> repositoryInterface, Class<?> entityBase) implements InvocationHandler {

    @Override
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    public Object invoke(final Object proxy, final Method method, final Object[] args) {
      if (method.getDeclaringClass() == Object.class) {
        return switch (method.getName()) {
          case "equals" -> proxy == args[0];
          case "hashCode" -> System.identityHashCode(proxy);
          default -> repositoryInterface.getSimpleName() + "[no entity]";
        };
      }
      throw new IllegalStateException(repositoryInterface.getSimpleName() + " is not available: define a class with "
          + "@Table that extends " + entityBase.getName() + " in a package scanned by @EnableDinoDataJdbc");
    }
  }

  private record Handler(Class<?> repositoryInterface, SimpleDinoRepository<?, ?> target,
      Map<Method, RepositoryQuery> queries) implements InvocationHandler {

    @Override
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    public Object invoke(final Object proxy, final Method method, final Object[] args) throws Throwable {
      if (method.getDeclaringClass() == Object.class) {
        return switch (method.getName()) {
          case "equals" -> proxy == args[0];
          case "hashCode" -> System.identityHashCode(proxy);
          case "toString" -> repositoryInterface.getSimpleName() + "@" + target;
          default -> throw new UnsupportedOperationException(method.getName());
        };
      }
      if (method.isDefault() && method.getDeclaringClass() != DinoRepository.class) {
        return InvocationHandler.invokeDefault(proxy, method, args);
      }
      final RepositoryQuery query = queries.get(method);
      if (query != null) {
        return query.execute(target, args);
      }
      try {
        return method.invoke(target, args);
      } catch (InvocationTargetException e) {
        throw e.getCause();
      }
    }
  }
}
