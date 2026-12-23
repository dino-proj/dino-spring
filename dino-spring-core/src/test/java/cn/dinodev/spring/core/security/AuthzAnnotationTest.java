// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanFactory;

import cn.dinodev.spring.auth.annotation.CheckIgnore;
import cn.dinodev.spring.auth.annotation.CheckPermission;
import cn.dinodev.spring.auth.annotation.CheckRole;
import cn.dinodev.spring.auth.aop.AuthzMethodInterceptor;
import cn.dinodev.spring.auth.exception.AuthorizationException;
import cn.dinodev.spring.auth.session.AuthSession;
import cn.dinodev.spring.auth.support.WildcardPermission;

@DisplayName("权限注解：无 @CheckResource、不限用户类型、@CheckIgnore、未登录")
class AuthzAnnotationTest {

  static class Guarded {

    @CheckPermission("sys.iam:grant")
    public void permission() {
    }

    @CheckRole("admin")
    public void role() {
    }

    @CheckIgnore({ CheckIgnore.Type.ROLE, CheckIgnore.Type.PERMISSION })
    @CheckRole(value = "nobody", subjectType = "staff")
    @CheckPermission(value = "none:x", subjectType = "staff")
    public void ignored() {
    }
  }

  private static AuthSession session(final String role, final String permission) {
    final AuthSession session = mock(AuthSession.class);
    when(session.getSubjectType()).thenReturn("staff");
    when(session.getSubjectRoles()).thenReturn(List.of(role));
    when(session.getSubjectPermissions()).thenReturn(List.of(WildcardPermission.of(permission)));
    return session;
  }

  private static Object call(final AuthSession session, final String method) throws Throwable {
    final MethodInvocation invocation = mock(MethodInvocation.class);
    when(invocation.getMethod()).thenReturn(Guarded.class.getMethod(method));
    when(invocation.getThis()).thenReturn(new Guarded());
    when(invocation.proceed()).thenReturn("allowed");
    return new AuthzMethodInterceptor(() -> session, mock(BeanFactory.class)).invoke(invocation);
  }

  @Test
  @DisplayName("具有权限 / 角色时放行，缺少或未登录时拒绝")
  void annotations() throws Throwable {
    final AuthSession granted = session("admin", "sys.iam:grant");
    final AuthSession other = session("guest", "sys.iam:read");
    for (String method : List.of("permission", "role")) {
      assertEquals("allowed", call(granted, method), method);
      assertThrows(AuthorizationException.class, () -> call(other, method), method);
      assertThrows(AuthorizationException.class, () -> call(null, method), method);
    }
    assertEquals("allowed", call(other, "ignored"));
  }
}
