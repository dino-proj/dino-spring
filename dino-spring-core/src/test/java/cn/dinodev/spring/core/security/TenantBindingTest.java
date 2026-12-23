// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import cn.dinodev.spring.auth.session.AuthInfoProvider;
import cn.dinodev.spring.auth.session.DefaultAuthSessionOpenFilter;
import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.commons.context.DinoContextThreadLocalImpl;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.core.autoconfig.TenantArgumentResolver;
import cn.dinodev.spring.core.autoconfig.WebMvcConfig.TenantSupportInterceptor;
import cn.dinodev.spring.core.sys.tenant.TenantEntity;
import cn.dinodev.spring.core.sys.tenant.TenantService;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.UserService;
import cn.dinodev.spring.core.sys.user.UserServiceProvider;
import jakarta.servlet.ServletException;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("租户用户只能访问自己租户的路径（真实过滤器 + 拦截器）")
@SuppressWarnings({ "unchecked", "rawtypes" })
class TenantBindingTest {

  @RestController
  static class WhoAmI {

    private boolean reached;

    @GetMapping("/v1/{tenant_id}/whoami")
    public String whoami(final Tenant tenant) {
      reached = true;
      return tenant.getId() + "/" + ContextHelper.currentTenantId();
    }
  }

  private final DinoContext previous = ContextHelper.getDinoContext();
  private final WhoAmI controller = new WhoAmI();
  private MockMvc mvc;
  private String princ;

  @BeforeEach
  void setUp() {
    final var context = new DinoContextThreadLocalImpl();
    ContextHelper.setDinoContext(context);
    final UserType type = mock(UserType.class);
    when(type.isTenantUser()).thenReturn(true);
    when(type.getType()).thenReturn("staff");
    final User user = mock(User.class);
    when(user.getId()).thenReturn("u1");
    when(user.getStatus()).thenReturn("ok");
    when(user.getTenantId()).thenReturn("ta");
    when(user.getUserType()).thenReturn(type);
    final UserService userService = mock(UserService.class);
    when(userService.getUserById(any(), anyString())).thenReturn(Optional.of(user));
    final UserServiceProvider provider = mock(UserServiceProvider.class);
    when(provider.resolveUserType(anyString())).thenReturn(type);
    when(provider.resolveUserService(any())).thenReturn(userService);
    final TokenService tokens = mock(TokenService.class);
    when(tokens.checkLoginToken(any(), anyString())).thenReturn(true);
    final TenantService tenants = mock(TenantService.class);
    for (String id : List.of("ta", "tb")) {
      final Tenant tenant = mock(Tenant.class);
      when(tenant.getId()).thenReturn(id);
      final TenantEntity entity = new TenantEntity();
      entity.setId(id);
      when(tenants.getById(id)).thenReturn(entity);
      when(tenants.findTenantById(id)).thenReturn(tenant);
      when(tenants.projection(Tenant.class, entity)).thenReturn(tenant);
    }
    final var objectMapper = JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
    final var resolver = new DinoAuthSessionResolver("D-auth-token", true, tokens, tenants, provider, objectMapper,
        context, mock(AuthInfoProvider.class));
    final var interceptor = new TenantSupportInterceptor(context, tenants);
    mvc = MockMvcBuilders.standaloneSetup(controller)
        .setCustomArgumentResolvers(new TenantArgumentResolver())
        .addFilters(new DefaultAuthSessionOpenFilter(List.of(resolver))).addInterceptors(interceptor).build();
    princ = Base64.getUrlEncoder().encodeToString(
        "{\"tenant_id\":\"ta\",\"user_type\":\"staff\",\"user_id\":\"u1\",\"plt\":\"web\",\"guid\":\"g\"}"
            .getBytes(StandardCharsets.UTF_8));
  }

  @AfterEach
  void clear() {
    DinoContextThreadLocalImpl.remove();
    ContextHelper.setDinoContext(previous);
  }

  @Test
  @DisplayName("本租户路径可访问并注入 Tenant 参数")
  void ownTenant() throws Exception {
    final var response = mvc.perform(get("/v1/ta/whoami").header("D-auth-token", princ + ";tok")).andReturn()
        .getResponse();
    assertEquals("ta/ta", response.getContentAsString());
  }

  @Test
  @DisplayName("其他租户路径在进入控制器前被拒绝")
  void otherTenantRejected() {
    final var request = get("/v1/tb/whoami").header("D-auth-token", princ + ";tok");
    assertThrows(ServletException.class, () -> mvc.perform(request));
    assertFalse(controller.reached);
  }
}
