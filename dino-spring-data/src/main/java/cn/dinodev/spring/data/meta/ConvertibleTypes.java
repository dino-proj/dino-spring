// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.meta;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 通过字符串转换器（{@code GenericConverter}）存取的自定义类型注册表；注册后在映射中视为简单类型
 * （以字符串列存储），而不是 JSON。由数据层自动配置根据 {@code dataConversionService} 中的转换器注册。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public final class ConvertibleTypes {

  private static final Set<Class<?>> TYPES = ConcurrentHashMap.newKeySet();

  /** isRegistered 的结果缓存；注册新类型时清空。 */
  private static final Map<Class<?>, Boolean> RESULTS = new ConcurrentHashMap<>();

  private ConvertibleTypes() {
  }

  /**
   * 注册以字符串存储的类型（含子类型）。
   *
   * @param type 类型
   */
  public static void register(final Class<?> type) {
    TYPES.add(type);
    RESULTS.clear();
  }

  /**
   * @param type 类型
   * @return 是否已注册（含父类型/接口已注册的情况）
   */
  public static boolean isRegistered(final Class<?> type) {
    return RESULTS.computeIfAbsent(type, ConvertibleTypes::scan);
  }

  private static boolean scan(final Class<?> type) {
    for (Class<?> registered : TYPES) {
      if (registered.isAssignableFrom(type)) {
        return true;
      }
    }
    return false;
  }
}
