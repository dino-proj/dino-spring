// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * RFC 9562 UUIDv7：48 位毫秒时间戳 + 版本 + 12 位毫秒内计数（rand_a）+ 变体 + 62 位随机数（rand_b）。
 *
 * <p>同一实例生成的值严格递增：同一毫秒内计数加一，计数溢出时借用下一毫秒（时钟回拨时同样保持递增），
 * 因此字符串形式按字典序即按生成顺序排列。无锁实现，可在虚拟线程中使用。
 *
 * @author Cody Lu
 */
final class UuidV7Generator implements IdGenerator {

  private static final long COUNTER_BITS = 12;
  private static final long COUNTER_MASK = (1L << COUNTER_BITS) - 1;
  private static final long VERSION_7 = 0x7000L;
  private static final long VARIANT_MASK = 0x3FFF_FFFF_FFFF_FFFFL;
  private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;

  /** 上一次的（毫秒 << 12 | 计数）。 */
  private final AtomicLong last = new AtomicLong();
  private final SecureRandom random = new SecureRandom();

  @Override
  public UUID uuid() {
    final long now = System.currentTimeMillis() << COUNTER_BITS;
    final long next = last.updateAndGet(prev -> Math.max(now, prev + 1));
    final long msb = next >>> COUNTER_BITS << 16 | VERSION_7 | (next & COUNTER_MASK);
    final long lsb = random.nextLong() & VARIANT_MASK | VARIANT_RFC;
    return new UUID(msb, lsb);
  }
}
