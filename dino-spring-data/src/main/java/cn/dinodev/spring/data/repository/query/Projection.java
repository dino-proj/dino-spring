// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.query;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.BeanUtils;

import cn.dinodev.spring.commons.projection.InterfaceProjections;
import cn.dinodev.spring.commons.projection.ProjectionUtils;
import cn.dinodev.spring.data.meta.EntityMeta;

/**
 * 按返回类型决定查询列并转换结果：实体查询全部列；接口只查询 getter 对应的列（闭合投影）；
 * DTO 只查询能映射到实体属性的列。结果先按实体解码（JSON 等列可正确转换），再投影为目标类型。
 *
 * @param type 结果类型
 * @param properties 需要查询的实体属性；为空表示全部列
 * @param kind 投影种类
 */
record Projection(Class<?> type, List<String> properties, Kind kind) {

  /** 投影种类。 */
  enum Kind {
    ENTITY, INTERFACE, DTO
  }

  private static final Map<String, Projection> CACHE = new ConcurrentHashMap<>();

  static Projection of(final Class<?> type, final EntityMeta meta) {
    return CACHE.computeIfAbsent(meta.getDomainClass().getName() + "->" + type.getName(),
        key -> create(type, meta));
  }

  private static Projection create(final Class<?> type, final EntityMeta meta) {
    if (type.isAssignableFrom(meta.getDomainClass())) {
      // 仓库以实体基类声明时，按实际实体读取
      return new Projection(meta.getDomainClass(), List.of(), Kind.ENTITY);
    }
    if (EntityMeta.isSimpleType(type) || type.isArray() || Iterable.class.isAssignableFrom(type)
        || Map.class.isAssignableFrom(type)) {
      throw new IllegalArgumentException("unsupported result type " + type.getName()
          + "; use the entity, an interface projection or a DTO class");
    }
    return type.isInterface() ? interfaceProjection(type, meta) : dtoProjection(type, meta);
  }

  private static Projection interfaceProjection(final Class<?> type, final EntityMeta meta) {
    final List<String> properties = new ArrayList<>();
    for (Method method : type.getMethods()) {
      if (method.isDefault() || method.getParameterCount() != 0 || method.getReturnType() == void.class) {
        continue;
      }
      final String property = getterProperty(method.getName());
      if (property == null || meta.findColumn(property).isEmpty()) {
        throw new IllegalArgumentException("projection " + type.getSimpleName() + "." + method.getName()
            + "() does not match any property of " + meta.getDomainClass().getSimpleName());
      }
      properties.add(property);
    }
    return new Projection(type, List.copyOf(properties), Kind.INTERFACE);
  }

  private static Projection dtoProjection(final Class<?> type, final EntityMeta meta) {
    final List<String> properties = new ArrayList<>();
    for (PropertyDescriptor pd : BeanUtils.getPropertyDescriptors(type)) {
      if (pd.getWriteMethod() != null && meta.findColumn(pd.getName()).isPresent()) {
        properties.add(pd.getName());
      }
    }
    if (properties.isEmpty()) {
      throw new IllegalArgumentException("DTO " + type.getSimpleName() + " has no writable property matching "
          + meta.getDomainClass().getSimpleName());
    }
    return new Projection(type, List.copyOf(properties), Kind.DTO);
  }

  private static String getterProperty(final String name) {
    if (name.startsWith("get") && name.length() > 3) {
      return java.beans.Introspector.decapitalize(name.substring(3));
    }
    if (name.startsWith("is") && name.length() > 2) {
      return java.beans.Introspector.decapitalize(name.substring(2));
    }
    return null;
  }

  Object convert(final Object entity) {
    if (entity == null) {
      return null;
    }
    return switch (kind) {
      case ENTITY -> entity;
      case INTERFACE -> InterfaceProjections.create(type, entity);
      case DTO -> {
        final Object target = BeanUtils.instantiateClass(type);
        ProjectionUtils.projectProperties(entity, target);
        yield target;
      }
    };
  }
}
