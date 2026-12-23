// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.function.Consumer;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.core.security.config.SecurityProperties;
import cn.dinodev.spring.core.sys.tenant.TenantService;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.core.sys.user.UserService;
import cn.dinodev.spring.core.sys.user.UserServiceProvider;
import tools.jackson.databind.json.JsonMapper;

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

  /** 由自动配置创建，同时验证 bean 装配与配置项绑定。 */
  private static void withResolver(final boolean bearerEnabled, final Consumer<DinoAuthSessionResolver> action) {
    new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
        .withUserConfiguration(SecurityProperties.class, DinoAuthAutoConfig.class)
        .withPropertyValues(SecurityProperties.PREFIX + ".auth-header-name=D-auth-token",
            SecurityProperties.PREFIX + ".bearer-enabled=" + bearerEnabled)
        .withBean(TokenService.class, () -> mock(TokenService.class))
        .withBean(TenantService.class, () -> mock(TenantService.class))
        .withBean(UserServiceProvider.class, () -> mock(UserServiceProvider.class))
        .withBean(DinoContext.class, () -> mock(DinoContext.class))
        .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
        .run(ctx -> action.accept(ctx.getBean(DinoAuthSessionResolver.class)));
  }

  @Test
  @DisplayName("Authorization: Bearer 优先，其次自定义头部；非 Bearer 方案回退")
  void bearerFirst() {
    withResolver(true, resolver -> {
      assertEquals("p;t1", resolver.extractCredential(request("Bearer p;t1", "p;t2")));
      assertEquals("p;t1", resolver.extractCredential(request("bearer  p;t1 ", null)));
      assertEquals("p;t2", resolver.extractCredential(request("Basic abc", "p;t2")));
      assertEquals("p;t2", resolver.extractCredential(request("Bearer ", "p;t2")));
      assertEquals("p;t2", resolver.extractCredential(request(null, "p;t2")));
      assertNull(resolver.extractCredential(request(null, null)));
    });
  }

  @Test
  @DisplayName("关闭 Bearer 后只读自定义头部")
  void bearerDisabled() {
    withResolver(false, resolver -> {
      assertEquals("p;t2", resolver.extractCredential(request("Bearer p;t1", "p;t2")));
      assertNull(resolver.extractCredential(request("Bearer p;t1", null)));
    });
  }

  @Test
  @DisplayName("格式不正确的凭据按未登录处理")
  void malformedCredential() {
    withResolver(true, resolver -> {
      for (final var credential : new String[] { "abc", "!!!;x", "YWJj;x", "bnVsbA==;x" }) {
        assertNull(resolver.resolveSession(request("Bearer " + credential, null)), credential);
      }
    });
  }

  @Test
  @DisplayName("用户被禁用后，未过期的 token 按未登录处理，且不写入上下文")
  void inactiveUserRejected() {
    final var princ = Base64.getUrlEncoder()
        .encodeToString("{\"userType\":\"admin\",\"userId\":\"1\"}".getBytes(StandardCharsets.UTF_8));
    final var tokens = mock(TokenService.class);
    when(tokens.checkLoginToken(any(), any())).thenReturn(true);
    final var userType = mock(UserType.class);
    final User<Long> user = mock();
    final UserService<User<Long>, Long> users = mock();
    when(users.getUserById(userType, "1")).thenReturn(Optional.of(user));
    final var provider = mock(UserServiceProvider.class);
    doReturn(userType).when(provider).resolveUserType("admin");
    doReturn(users).when(provider).resolveUserService(userType);
    final var context = mock(DinoContext.class);
    final var resolver = new DinoAuthSessionResolver("D-auth-token", true, tokens, mock(TenantService.class), provider,
        JsonMapper.builder().build(), context, mock());

    for (final var status : new String[] { "deleted", "locked", null }) {
      when(user.getStatus()).thenReturn(status);
      assertNull(resolver.resolveSession(request("Bearer " + princ + ";x", null)), status);
    }
    verify(context, never()).currentUser(any());
    when(user.getStatus()).thenReturn("ok");
    assertNotNull(resolver.resolveSession(request("Bearer " + princ + ";x", null)));
  }
}
