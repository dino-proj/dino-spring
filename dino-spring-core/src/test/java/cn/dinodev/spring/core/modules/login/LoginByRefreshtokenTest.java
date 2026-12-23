// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;

import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.commons.exception.BusinessException;
import cn.dinodev.spring.commons.request.PostBody;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.core.sys.token.Token;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.UserService;
import cn.dinodev.spring.core.sys.user.UserServiceProvider;

@DisplayName("刷新 Token 登录")
class LoginByRefreshtokenTest {

  private final TokenService tokenService = mock();
  private final UserServiceProvider provider = mock();

  private void assertDenied(final Executable refresh) {
    final var error = assertThrows(BusinessException.class, refresh);
    assertEquals(Status.CODE.FAIL_LOGIN_DENNY.getCode(), error.getCode());
    verifyNoInteractions(this.tokenService);
  }

  @Test
  @DisplayName("用户被禁用后不能再刷新 token")
  @SuppressWarnings("unchecked")
  void inactiveUserDenied() {
    final User<Long> user = mock();
    when(user.getStatus()).thenReturn("locked");
    final UserService<User<Long>, Long> users = mock();
    when(users.getUserById(any(), any())).thenReturn(Optional.of(user));
    doReturn(users).when(this.provider).resolveUserService(any());

    final LoginByRefreshtoken<User<Long>, Long> login = mock(LoginByRefreshtoken.class, CALLS_REAL_METHODS);
    doReturn(this.provider).when(login).userServiceProvider();
    doReturn(this.tokenService).when(login).tokenService();
    final var req = new PostBody<LoginByRefreshtoken.RefreshtokenLoginBody>();
    req.setBody(new LoginByRefreshtoken.RefreshtokenLoginBody());
    assertDenied(() -> login.byRefreshToken(req));
  }

  @Test
  @DisplayName("租户取自请求：token 写入当前租户；租户用户没有租户时拒绝，平台用户不需要租户")
  @SuppressWarnings("unchecked")
  void tenantFromRequest() {
    final User<Long> user = mock();
    final UserType type = mock();
    when(user.getStatus()).thenReturn("ok");
    when(user.getUserType()).thenReturn(type);
    final UserService<User<Long>, Long> users = mock();
    when(users.getUserById(any(), any())).thenReturn(Optional.of(user));
    doReturn(users).when(this.provider).resolveUserService(any());
    when(this.tokenService.refreshLoginToken(any(), any(), any())).thenReturn(Optional.of(new Token()));
    final LoginByRefreshtoken<User<Long>, Long> login = mock(LoginByRefreshtoken.class, CALLS_REAL_METHODS);
    doReturn(this.provider).when(login).userServiceProvider();
    doReturn(this.tokenService).when(login).tokenService();
    final var req = new PostBody<LoginByRefreshtoken.RefreshtokenLoginBody>();
    req.setBody(new LoginByRefreshtoken.RefreshtokenLoginBody());

    final DinoContext context = mock();
    try (var helper = mockStatic(ContextHelper.class)) {
      helper.when(ContextHelper::currentTenant).thenAnswer(call -> context.currentTenant());
      assertNull(login.byRefreshToken(req).getData().getCurrentTenant());

      when(type.isTenantUser()).thenReturn(true);
      final var error = assertThrows(BusinessException.class, () -> login.byRefreshToken(req));
      assertEquals(Status.CODE.FAIL_TENANT_NOT_EXIST.getCode(), error.getCode());

      final Tenant tenant = mock();
      when(tenant.getId()).thenReturn("ta");
      when(context.currentTenant()).thenReturn(tenant);
      assertEquals(tenant, login.byRefreshToken(req).getData().getCurrentTenant());
      final ArgumentCaptor<TokenPrincaple> princ = ArgumentCaptor.forClass(TokenPrincaple.class);
      verify(this.tokenService, times(2)).refreshLoginToken(princ.capture(), any(), any());
      assertEquals("ta", princ.getValue().getTenantId());

      when(user.getTenantId()).thenReturn("tb");
      final var foreign = assertThrows(BusinessException.class, () -> login.byRefreshToken(req));
      assertEquals(Status.CODE.FAIL_LOGIN_DENNY.getCode(), foreign.getCode(), "user of another tenant");
    }
  }
}
