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

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import cn.dinodev.spring.commons.exception.BusinessException;
import cn.dinodev.spring.commons.request.PostBody;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.core.modules.login.tenanted.LoginByRefreshtokenTenanted;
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

    final LoginByRefreshtokenTenanted<User<Long>, Long> tenanted = mock(LoginByRefreshtokenTenanted.class,
        CALLS_REAL_METHODS);
    doReturn(this.provider).when(tenanted).userServiceProvider();
    doReturn(this.tokenService).when(tenanted).tokenService();
    final var tenantedReq = new PostBody<LoginByRefreshtokenTenanted.RefreshtokenLoginBody>();
    tenantedReq.setBody(new LoginByRefreshtokenTenanted.RefreshtokenLoginBody());
    assertDenied(() -> tenanted.byRefreshToken(mock(Tenant.class), tenantedReq));
  }
}
