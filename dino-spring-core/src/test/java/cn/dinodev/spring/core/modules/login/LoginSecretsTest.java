// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.core.sys.user.PasswordHashes;
import cn.dinodev.spring.core.sys.user.UserService;

@DisplayName("用户密码：兼容历史格式与升级")
@SuppressWarnings("unchecked")
class LoginSecretsTest {

  /** HMAC-SHA1("key", "password=secret1&username=alice")，升级前的入库格式。 */
  private static final String LEGACY = "f6e7f9791a03609d4657830bf0834a118ff4e884";

  private static User<Long> user(final String passwordHash) {
    final User<Long> user = mock(User.class);
    when(user.getId()).thenReturn(7L);
    when(user.getLoginName()).thenReturn("alice");
    when(user.getSecretKey()).thenReturn("key");
    when(user.getPasswordHash()).thenReturn(passwordHash);
    return user;
  }

  @Test
  @DisplayName("历史哈希仍可登录，并可升级为新格式")
  void legacyHashVerifiesAndUpgrades() {
    final UserService<User<Long>, Long> service = mock(UserService.class);
    final AtomicReference<String> upgraded = new AtomicReference<>();
    doAnswer(call -> {
      upgraded.set(((Supplier<String>) call.getArgument(2)).get());
      return null;
    }).when(service).upgradePasswordHash(any(), eq("7"), any());

    assertFalse(LoginUtils.verifyUserPassword(user(LEGACY), "wrong", service));
    verify(service, never()).upgradePasswordHash(any(), any(), any());
    assertTrue(LoginUtils.verifyUserPassword(user(LEGACY), "secret1", service));
    assertTrue(LoginUtils.verifyUserPassword(user(LEGACY.toUpperCase(java.util.Locale.ROOT)), "secret1", service));

    final String current = upgraded.get();
    assertTrue(current.length() <= 128, "fits password_hash column");
    assertFalse(PasswordHashes.needsUpgrade(current));
    assertTrue(PasswordHashes.verify(user(current), "secret1"));
    assertFalse(PasswordHashes.verify(user(current), "secret2"));
    assertNotEquals(current, PasswordHashes.encode("secret1"), "salted");
  }

  @Test
  @DisplayName("升级失败不影响登录；没有密码或哈希损坏时验证失败而不是抛异常")
  void failuresAreContained() {
    final UserService<User<Long>, Long> service = mock(UserService.class);
    doThrow(new IllegalStateException("db down")).when(service).upgradePasswordHash(any(), any(), any());
    assertTrue(LoginUtils.verifyUserPassword(user(LEGACY), "secret1", service));
    for (String broken : new String[] { null, "", "pbkdf2-sha256$", "pbkdf2-sha256$x$AAAA$AAAA",
        "pbkdf2-sha256$1000$AAAA$" }) {
      assertFalse(PasswordHashes.verify(user(broken), "secret1"), broken);
    }
    assertEquals(false, PasswordHashes.verify(user(LEGACY), null));
  }
}
