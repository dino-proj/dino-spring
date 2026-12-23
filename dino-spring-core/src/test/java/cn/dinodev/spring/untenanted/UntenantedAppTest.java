// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.untenanted;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import cn.dinodev.spring.core.modules.iam.IamService;
import cn.dinodev.spring.core.modules.iam.RoleRepository;
import cn.dinodev.spring.core.modules.task.TaskService;
import cn.dinodev.spring.core.sys.dictionary.DictItemRepository;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.MissingTenantException;

/**
 * 框架实体不分租户时，没有租户上下文也能使用；同一应用中按租户隔离的实体不受影响。
 */
@SpringJUnitConfig(UntenantedApp.class)
@EnabledIfEnvironmentVariable(named = "DINO_IT_PG_URL", matches = ".+")
@DisplayName("框架实体不分租户的应用")
class UntenantedAppTest {

  @Autowired
  private TokenService tokenService;
  @Autowired
  private IamService iamService;
  @Autowired
  private RoleRepository roles;
  @Autowired
  private TaskService taskService;
  @Autowired
  private DictItemRepository dictItems;
  @Autowired
  private UntenantedApp.AppUserRepository users;
  @Autowired
  private UntenantedApp.OrderRepository orders;
  @Autowired
  private JdbcTemplate jdbc;

  @Test
  @DisplayName("登录 token：保留的租户列写入默认值")
  void token() {
    final var princ = TokenPrincaple.builder().tenantId("").userType("client").userId("1").plt("app").guid("g").build();
    final var token = tokenService.genLoginToken(princ, "s");
    assertTrue(tokenService.checkLoginToken(princ, token.getToken()));
    assertEquals("", jdbc.queryForObject("SELECT tenant_id FROM sys_token", String.class));
    final var refreshed = tokenService.refreshLoginToken(princ, "s", token.getRefreshToken()).orElseThrow();
    assertFalse(tokenService.checkLoginToken(princ, token.getToken()));
    assertEquals("1", tokenService.findByToken(refreshed.getToken(), "client").orElseThrow().getUserId());
  }

  @Test
  @DisplayName("角色：租户为空时可授予、查询、撤销")
  void roles() {
    final var role = roles.newEntity();
    role.setCode("admin");
    role.setName("管理员");
    role.setPermissions(List.of("a:b"));
    final Long roleId = roles.insert(role).getId();
    assertEquals(1, iamService.grantRoles(null, "admin", "7", List.of(roleId)));
    assertEquals(List.of("a:b"), iamService.getUserPermissions(null, "admin", "7"));
    assertEquals(List.of("admin"), iamService.getUserRoles(null, "admin", "7"));
    assertEquals(1, iamService.revokeRoles(null, "admin", "7", List.of(roleId)));
    assertTrue(iamService.getUserRoles(null, "admin", "7").isEmpty());
  }

  @Test
  @DisplayName("任务：没有租户时创建并更新状态")
  void task() {
    final var task = taskService.runStepTask("t", 2, Duration.ofSeconds(5), observer -> {
      observer.updateStep(2);
      return true;
    });
    final var done = taskService.getTaskInfo(task.getId());
    assertEquals("succeed", done.getStatus());
    assertEquals(2, done.getTaskCurrentStep());
  }

  @Test
  @DisplayName("用户表没有租户列时按手机号、登录名查询")
  void users() {
    jdbc.update("INSERT INTO app_user (mobile, login_name, status) VALUES ('139', 'bob', 'ok')");
    assertEquals("bob", users.findUserByMobile(null, "139").orElseThrow().getLoginName());
    final var bob = users.findUserByLoginName(null, "bob").orElseThrow();
    users.updateLastLogin(null, bob.getId());
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM app_user WHERE last_login_at IS NOT NULL", Integer.class));
  }

  @Test
  @DisplayName("自己的租户实体仍然隔离；没有定义实体的模块使用时给出提示")
  void mixed() {
    final var order = new UntenantedApp.Order();
    order.setName("o");
    final Long id = DataScope.runAsTenant("ta", () -> orders.insert(order)).getId();
    assertThrows(MissingTenantException.class, () -> orders.findById(id));
    assertTrue(DataScope.runAsTenant("tb", () -> orders.findById(id)).isEmpty());
    order.setName("renamed");
    DataScope.runAsTenant("ta", () -> orders.update(order));
    assertEquals("ta", jdbc.queryForObject("SELECT tenant_id FROM app_order WHERE name = 'renamed'", String.class));

    final var error = assertThrows(IllegalStateException.class, () -> dictItems.listDictItems("k"));
    assertTrue(error.getMessage().contains("DictItemEntityBase"), error.getMessage());
  }
}
