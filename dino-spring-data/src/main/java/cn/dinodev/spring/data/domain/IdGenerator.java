// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

import java.util.UUID;

/**
 * 应用侧生成的主键：{@code @GeneratedValue} 标注、类型为 {@link String} 或 {@link UUID} 的主键在插入时为空则由此生成
 * （与 Hibernate 对 UUID 类型主键的 AUTO 策略一致）；数值主键仍由数据库自增生成。
 *
 * <p>默认随机 UUID（v4，字符串带连字符）；注册同类型 Bean 可替换，例如时间有序的 UUIDv7。
 *
 * @author Cody Lu
 */
@FunctionalInterface
public interface IdGenerator {

  /**
   * @return 新的 UUID
   */
  UUID uuid();

  /**
   * @return 随机 UUID（v4）生成器
   */
  static IdGenerator randomUuid() {
    return UUID::randomUUID;
  }
}
