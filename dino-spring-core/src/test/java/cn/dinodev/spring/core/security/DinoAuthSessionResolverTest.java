// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("认证凭据提取")
class DinoAuthSessionResolverTest {

  private static MockHttpServletRequest request(final String authorization, final String custom) {
    final var req = new MockHttpServletRequest();
    if (authorization != null) {
      req.addHeader("Authorization", authorization);
    }
    if (custom != null) {
      req.addHeader("D-auth-token", custom);
    }
    return req;
  }

  @Test
  @DisplayName("Authorization: Bearer 优先，其次自定义头部；非 Bearer 方案回退")
  void bearerFirst() {
    final var resolver = new DinoAuthSessionResolver("D-auth-token", true);
    assertEquals("p;t1", resolver.extractCredential(request("Bearer p;t1", "p;t2")));
    assertEquals("p;t1", resolver.extractCredential(request("bearer  p;t1 ", null)));
    assertEquals("p;t2", resolver.extractCredential(request("Basic abc", "p;t2")));
    assertEquals("p;t2", resolver.extractCredential(request("Bearer ", "p;t2")));
    assertEquals("p;t2", resolver.extractCredential(request(null, "p;t2")));
    assertNull(resolver.extractCredential(request(null, null)));
  }

  @Test
  @DisplayName("关闭 Bearer 后只读自定义头部")
  void bearerDisabled() {
    final var resolver = new DinoAuthSessionResolver("D-auth-token", false);
    assertEquals("p;t2", resolver.extractCredential(request("Bearer p;t1", "p;t2")));
    assertNull(resolver.extractCredential(request("Bearer p;t1", null)));
  }
}
