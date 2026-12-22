// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

import java.util.UUID;

/**
 * 应用侧生成的主键：{@code @GeneratedValue} 标注、类型为 {@link String} 或 {@link UUID} 的主键在插入时为空则由此生成
 * （与 Hibernate 对 UUID 类型主键的 AUTO 策略一致）；数值主键仍由数据库自增生成。
 *
 * <p>默认 UUIDv7（时间有序：B-tree 索引按时间追加写入，字符串按字典序即按生成顺序）；注册同类型 Bean 可替换。
 * 需要由数据库生成（列 DEFAULT，插入后经 RETURNING 取回）时，在主键上标注 {@code @GeneratedValue(strategy = IDENTITY)}。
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
   * @return UUIDv7 生成器（RFC 9562，单实例内严格递增）
   */
  static IdGenerator uuidV7() {
    return new UuidV7Generator();
  }

  /**
   * @return 随机 UUID（v4）生成器
   */
  static IdGenerator randomUuid() {
    return UUID::randomUUID;
  }
}
