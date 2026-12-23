// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;

import org.apache.commons.codec.digest.DigestUtils;
import org.jspecify.annotations.Nullable;

import lombok.experimental.UtilityClass;

/**
 * Token 的生成、入库格式与比较。
 *
 * <p>入库格式有两种：明文（历史数据及默认），或 {@code sha256:<十六进制摘要>}。
 * 带前缀的值只与摘要比较，不与请求中的值直接比较，因此泄露的摘要不能当作 Token 使用。
 *
 * @author Cody Lu
 * @since 2026-12-22
 */
@UtilityClass
class TokenSecrets {

  /** 摘要入库时的前缀。 */
  static final String HASH_PREFIX = "sha256:";

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final int TOKEN_BYTES = 32;

  /** 生成 256 位随机 Token（64 位十六进制）。 */
  static String generate() {
    final byte[] bytes = new byte[TOKEN_BYTES];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }

  static boolean isHashed(@Nullable final String stored) {
    return stored != null && stored.startsWith(HASH_PREFIX);
  }

  static String hash(final String token) {
    return HASH_PREFIX + DigestUtils.sha256Hex(token.toLowerCase(Locale.ROOT));
  }

  /** 校验请求中的 Token 与入库的值是否一致（不区分大小写，常量时间）。 */
  static boolean matches(@Nullable final String stored, @Nullable final String presented) {
    if (stored == null || stored.isEmpty() || presented == null) {
      return false;
    }
    return isHashed(stored) ? constantTimeEquals(stored, hash(presented)) : constantTimeEquals(stored, presented);
  }

  /** 不区分大小写的常量时间比较。 */
  static boolean constantTimeEquals(final String expected, final String actual) {
    return MessageDigest.isEqual(expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
        actual.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
  }
}
