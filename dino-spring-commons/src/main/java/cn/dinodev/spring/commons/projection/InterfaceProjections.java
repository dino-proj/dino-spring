// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.projection;

import java.beans.PropertyDescriptor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.BeanUtils;
import org.springframework.core.ResolvableType;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

/**
 * 接口投影：以 JDK 动态代理把源对象（Bean 或 Map）的属性按 getter 暴露为接口。
 * <ul>
 *   <li>{@code getXxx()} / {@code isXxx()} 读取源对象属性 {@code xxx}；源为 Map 时读取同名 key；</li>
 *   <li>返回类型为接口且值不是其实例时递归投影，集合元素同理；</li>
 *   <li>default 方法按接口实现调用；其他方法抛出 {@link UnsupportedOperationException}。</li>
 * </ul>
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class InterfaceProjections {

  private static final Map<Class<?>, Map<Method, Accessor>> ACCESSOR_CACHE = new ConcurrentHashMap<>();

  private static final Map<Class<?>, Map<String, Method>> READER_CACHE = new ConcurrentHashMap<>();

  private InterfaceProjections() {
  }

  /**
   * 创建投影，源为 null 时返回 null。
   *
   * @param <R> 接口类型
   * @param projectionType 接口
   * @param source 源对象
   * @return 投影对象
   */
  public static <R> R create(final Class<R> projectionType, final Object source) {
    if (source == null) {
      return null;
    }
    if (!projectionType.isInterface()) {
      throw new IllegalArgumentException(projectionType.getName() + " is not an interface");
    }
    if (projectionType.isInstance(source)) {
      return projectionType.cast(source);
    }
    final Object proxy = Proxy.newProxyInstance(projectionType.getClassLoader(), new Class<?>[] { projectionType },
        new Handler(projectionType, source));
    return projectionType.cast(proxy);
  }

  /**
   * 接口方法的解析结果（按接口缓存）。
   *
   * @param property 属性名，非 getter 为 null
   * @param returnType 返回类型
   */
  private record Accessor(String property, ResolvableType returnType) {
  }

  private static Map<Method, Accessor> accessors(final Class<?> type) {
    return ACCESSOR_CACHE.computeIfAbsent(type, key -> {
      final Map<Method, Accessor> map = new HashMap<>();
      for (Method m : key.getMethods()) {
        if (!m.isDefault() && m.getDeclaringClass() != Object.class) {
          map.put(m, new Accessor(propertyName(m), ResolvableType.forMethodReturnType(m, key)));
        }
      }
      return Map.copyOf(map);
    });
  }

  private static Map<String, Method> readers(final Class<?> sourceType) {
    return READER_CACHE.computeIfAbsent(sourceType, key -> {
      final Map<String, Method> map = new HashMap<>();
      for (PropertyDescriptor pd : BeanUtils.getPropertyDescriptors(key)) {
        final Method read = pd.getReadMethod();
        if (read != null && read.getDeclaringClass() != Object.class) {
          ReflectionUtils.makeAccessible(read);
          map.put(pd.getName(), read);
        }
      }
      return Map.copyOf(map);
    });
  }

  /**
   * 投影代理的调用处理器。
   */
  private static final class Handler implements InvocationHandler {

    private final Class<?> type;
    private final Object source;
    private final Map<Method, Accessor> accessors;
    private final Map<String, Method> readers;

    Handler(final Class<?> type, final Object source) {
      this.type = type;
      this.source = source;
      this.accessors = accessors(type);
      this.readers = source instanceof Map ? null : readers(source.getClass());
    }

    @Override
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    public Object invoke(final Object proxy, final Method method, final Object[] args) throws Throwable {
      if (method.getDeclaringClass() == Object.class) {
        return switch (method.getName()) {
          case "equals" -> proxy == args[0];
          case "hashCode" -> System.identityHashCode(proxy);
          default -> type.getSimpleName() + "Projection" + toMap();
        };
      }
      if (method.isDefault()) {
        return InvocationHandler.invokeDefault(proxy, method, args);
      }
      final Accessor accessor = accessors.get(method);
      if (accessor == null || accessor.property() == null) {
        throw new UnsupportedOperationException("Not a getter: " + method);
      }
      return adapt(accessor.returnType(), read(accessor.property()));
    }

    private Object read(final String property) {
      if (readers == null) {
        return ((Map<?, ?>) source).get(property);
      }
      final Method reader = readers.get(property);
      return reader == null ? null : ReflectionUtils.invokeMethod(reader, source);
    }

    private Map<String, Object> toMap() {
      final Map<String, Object> map = new LinkedHashMap<>();
      accessors.values().stream().map(Accessor::property).filter(java.util.Objects::nonNull).distinct()
          .forEach(p -> map.put(p, read(p)));
      return map;
    }
  }

  static String propertyName(final Method method) {
    if (method.getParameterCount() != 0 || method.getReturnType() == void.class) {
      return null;
    }
    final String name = method.getName();
    if (name.startsWith("get") && name.length() > 3) {
      return decapitalize(name.substring(3));
    }
    if (name.startsWith("is") && name.length() > 2
        && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
      return decapitalize(name.substring(2));
    }
    return null;
  }

  private static String decapitalize(final String text) {
    return Character.toLowerCase(text.charAt(0)) + text.substring(1);
  }

  private static Object adapt(final ResolvableType target, final Object value) {
    if (value == null) {
      return null;
    }
    final Class<?> raw = target.resolve(Object.class);
    if (raw.isInterface() && !raw.isInstance(value) && !Collection.class.isAssignableFrom(raw)
        && !Map.class.isAssignableFrom(raw)) {
      return create(raw, value);
    }
    if (Collection.class.isAssignableFrom(raw) && value instanceof Collection<?> col) {
      final Class<?> element = target.getGeneric(0).resolve(Object.class);
      if (element.isInterface() && !ClassUtils.isPrimitiveOrWrapper(element)) {
        final List<Object> list = new ArrayList<>(col.size());
        for (Object item : col) {
          list.add(element.isInstance(item) || item == null ? item : create(element, item));
        }
        return list;
      }
    }
    return value;
  }
}
