// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.config;

import java.io.Serializable;

import jakarta.annotation.Nullable;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;

/**
 * 配置值的持久化包装类型，用于将任意值以JSON形式存储到 conf_value 列。
 * <p>
 * Spring Data JDBC 无法为 {@link Object} 类型的属性注册转换器，因此通过该类型承载配置值，
 * 并由 {@link cn.dinodev.spring.core.converts.ConfigValueToPGobjectConverter} 和
 * {@link cn.dinodev.spring.core.converts.PGobjectToConfigValueConverter} 完成读写转换。
 * </p>
 *
 * @author Cody Lu
 */
@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ConfigValue implements Serializable {

  private static final long serialVersionUID = 1L;

  /**
   * 配置值，可以是原始类型、数组或JSON对象
   */
  @Nullable
  Object value;

  /**
   * 包装配置值
   * @param value 配置值
   * @return 包装后的配置值
   */
  public static ConfigValue of(@Nullable Object value) {
    return new ConfigValue(value);
  }
}
