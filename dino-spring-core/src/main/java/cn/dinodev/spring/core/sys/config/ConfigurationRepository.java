// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.config;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import jakarta.annotation.Nonnull;

import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import cn.dinodev.spring.data.scope.DataScope;

/**
 *
 * @author Cody Lu
 */

@NoRepositoryBean
public interface ConfigurationRepository<T extends Configuration> extends DinoRepository<T, Long> {

  /**
   * 根据Key查询一组属性
   * @param tenantId
   * @param key
   * @param scopes
   * @return
   */
  default List<T> queryPropertiesByKeyInScope(String tenantId, String key, @Nonnull Scope... scopes) {
    return queryPropertiesByKeyInScopeNames(tenantId, key, scopeNames(scopes));
  }

  /**
   * 根据Key查询一组属性
   * @param tenantId
   * @param key
   * @param scopeNames Scope名称集合
   * @return
   */
  default List<T> queryPropertiesByKeyInScopeNames(String tenantId, String key, List<String> scopeNames) {
    return DataScope.runAsTenant(tenantId,
        () -> list(select().eq(column("conf_key"), key).in(column("scope"), scopeNames)));
  }

  /**
   * 查询一个属性
   *
   * @param tenantId
   * @param key
   * @param scopes
   * @return
   */
  default Optional<T> queryOnePropertyByKeyInScope(String tenantId, String key, @Nonnull final Scope... scopes) {
    var props = queryPropertiesByKeyInScope(tenantId, key, scopes);
    return props.stream().reduce(this::prorityProperty);
  }

  /**
   * 获取以group开头的配置
   * @param tenantId
   * @param group
   * @param scopes
   * @return
   */
  default List<T> queryPropertiesByGroupInScope(String tenantId, String group, @Nonnull Scope... scopes) {
    final List<String> names = scopeNames(scopes);
    return DataScope.runAsTenant(tenantId,
        () -> list(select().startsWith(column("conf_key"), group).in(column("scope"), names)));
  }

  /**
   * 获取Key匹配指定模式的配置
   * @param tenantId
   * @param keyPattern LIKE 匹配模式
   * @param scopeNames Scope名称集合
   * @return
   */
  default List<T> queryPropertiesByKeyPatternInScopeNames(String tenantId, String keyPattern, List<String> scopeNames) {
    return DataScope.runAsTenant(tenantId,
        () -> list(select().likePattern(column("conf_key"), keyPattern).in(column("scope"), scopeNames)));
  }

  /**
   * 将Scope转换为名称列表，用于SQL参数绑定
   * @param scopes
   * @return
   */
  private static List<String> scopeNames(Scope... scopes) {
    return Arrays.stream(scopes).map(Scope::getName).toList();
  }

  /**
   * 查询属性，并放入Map
   *
   * @param tenantId
   * @param group
   * @param scopes
   * @return
   */
  default Map<String, T> queryMapPropertiesByGroupInScope(String tenantId, String group, Scope... scopes) {
    var start = group.length();
    var props = queryPropertiesByGroupInScope(tenantId, group, scopes);
    return props.stream().collect(Collectors.groupingBy(p -> p.getKey().substring(start)))//
        .entrySet().stream().collect(Collectors.toMap(//
            Map.Entry::getKey, //
            e -> e.getValue().stream().reduce(this::prorityProperty).get()));
  }

  /**
   * 属性优先级比较
   * @param left 左侧属性
   * @param right 右侧属性
   * @return 优先级更高的属性
   */
  default T prorityProperty(T left, T right) {
    return left.getScope().getOrder() > right.getScope().getOrder() ? left : right;
  }

  /**
   * 删除属性
   * @param tenantId
   * @param key
   * @param scope
   * @param scopeValue
   */
  default void removeProperty(String tenantId, String key, @Nonnull Scope scope, String scopeValue) {
    queryOnePropertyByKeyInScope(tenantId, key, scope).ifPresent(c -> this.deleteById(c.getId()));
  }
}
