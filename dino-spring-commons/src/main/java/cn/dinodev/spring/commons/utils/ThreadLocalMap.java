// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.utils;

import java.util.HashMap;
import java.util.Map;

/**
 * 线程内的键值存储（普通 {@link ThreadLocal}，<b>不会</b>被子线程继承）。
 * <p>
 * 跨线程传递请使用 {@link cn.dinodev.spring.commons.context.ContextPropagation} 显式捕获与恢复，
 * 避免线程池中的线程永久继承创建它的请求的用户 / 租户。
 *
 * @author Cody Lu
 */
public class ThreadLocalMap {

  private final ThreadLocal<Map<String, Object>> holder = new ThreadLocal<>();

  /**
   * @param key 键
   * @param value 值，为 null 时删除
   */
  public void put(final String key, final Object value) {
    if (value == null) {
      remove(key);
      return;
    }
    Map<String, Object> map = holder.get();
    if (map == null) {
      map = new HashMap<>(4);
      holder.set(map);
    }
    map.put(key, value);
  }

  /**
   * @param <T> 值类型
   * @param key 键
   * @return 值
   */
  public <T> T get(final String key) {
    final Map<String, Object> map = holder.get();
    return map == null ? null : TypeUtils.cast(map.get(key));
  }

  /**
   * @param <T> 值类型
   * @param key 键
   * @param defaultValue 默认值
   * @return 值
   */
  public <T> T getOrDefault(final String key, final T defaultValue) {
    final T value = get(key);
    return value == null ? defaultValue : value;
  }

  /**
   * @param key 键
   */
  public void remove(final String key) {
    final Map<String, Object> map = holder.get();
    if (map != null) {
      map.remove(key);
      if (map.isEmpty()) {
        holder.remove();
      }
    }
  }

  /**
   * 清空当前线程的全部值。
   */
  public void clear() {
    holder.remove();
  }

  /**
   * @return 当前线程全部值的副本（用于跨线程传递），没有值时为 null
   */
  public Map<String, Object> snapshot() {
    final Map<String, Object> map = holder.get();
    return map == null || map.isEmpty() ? null : new HashMap<>(map);
  }

  /**
   * 用快照替换当前线程的全部值。
   *
   * @param snapshot {@link #snapshot()} 的结果，可为 null
   */
  public void restore(final Map<String, Object> snapshot) {
    if (snapshot == null || snapshot.isEmpty()) {
      holder.remove();
    } else {
      holder.set(new HashMap<>(snapshot));
    }
  }
}
