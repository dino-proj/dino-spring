// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.user;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.jspecify.annotations.Nullable;

import cn.dinodev.spring.commons.sys.User;
import lombok.experimental.UtilityClass;

/**
 * 用户密码的入库格式与校验。
 *
 * <ul>
 * <li>当前格式：{@code pbkdf2-sha256$<迭代次数>$<盐>$<摘要>}，加盐慢哈希，长度不超过 128。</li>
 * <li>历史格式：HMAC-SHA1(secretKey, "password=..&amp;username=..") 的十六进制，只用于校验。</li>
 * </ul>
 *
 * @author Cody Lu
 * @since 2026-12-22
 */
@UtilityClass
public class PasswordHashes {

  private static final String PREFIX = "pbkdf2-sha256$";
  private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
  private static final int ITERATIONS = 600_000;
  private static final int SALT_BYTES = 16;
  private static final int HASH_BYTES = 32;
  private static final int PARTS = 4;
  private static final SecureRandom RANDOM = new SecureRandom();

  /**
   * 以当前格式计算密码哈希。
   *
   * @param password 密码
   * @return 可直接存入 password_hash 的值
   */
  public static String encode(final String password) {
    final byte[] salt = new byte[SALT_BYTES];
    RANDOM.nextBytes(salt);
    final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
    return PREFIX + ITERATIONS + '$' + encoder.encodeToString(salt) + '$'
        + encoder.encodeToString(derive(password, salt, ITERATIONS, HASH_BYTES));
  }

  /**
   * 是否需要升级为当前格式（历史格式，或迭代次数低于当前值）。
   *
   * @param stored 入库的哈希
   * @return 是否需要升级
   */
  public static boolean needsUpgrade(final String stored) {
    return !stored.startsWith(PREFIX) || !stored.startsWith(PREFIX + ITERATIONS + '$');
  }

  /**
   * 校验密码，兼容历史格式。
   *
   * @param user 用户
   * @param password 密码
   * @return 是否匹配；用户没有设置密码时为 false
   */
  public static boolean verify(final User<?> user, @Nullable final String password) {
    final String stored = user.getPasswordHash();
    if (stored == null || stored.isBlank() || password == null) {
      return false;
    }
    if (stored.startsWith(PREFIX)) {
      return verifyCurrent(stored, password);
    }
    final String secretKey = user.getSecretKey();
    if (secretKey == null || secretKey.isEmpty()) {
      return false;
    }
    final String legacy = legacyHash(secretKey, String.valueOf(user.getLoginName()), password);
    return MessageDigest.isEqual(stored.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
        legacy.getBytes(StandardCharsets.UTF_8));
  }

  /** 与 TokenService.siginParams 一致。 */
  private static String legacyHash(final String secretKey, final String username, final String password) {
    final String text = Map.of("username", username, "password", password).entrySet().stream()
        .map(kv -> kv.getKey() + '=' + kv.getValue()).sorted().collect(Collectors.joining("&"));
    return new HmacUtils(HmacAlgorithms.HMAC_SHA_1, secretKey).hmacHex(text);
  }

  private static boolean verifyCurrent(final String stored, final String password) {
    final String[] parts = stored.split("\\$");
    if (parts.length != PARTS) {
      return false;
    }
    final byte[] expected;
    final byte[] actual;
    try {
      final Base64.Decoder decoder = Base64.getUrlDecoder();
      expected = decoder.decode(parts[3]);
      actual = derive(password, decoder.decode(parts[2]), Integer.parseInt(parts[1]), expected.length);
    } catch (IllegalArgumentException e) {
      // 入库的值被截断或损坏
      return false;
    }
    return MessageDigest.isEqual(expected, actual);
  }

  private static byte[] derive(final String password, final byte[] salt, final int iterations, final int length) {
    final PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, length * Byte.SIZE);
    try {
      return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(ALGORITHM + " is not available", e);
    } finally {
      spec.clearPassword();
    }
  }
}
