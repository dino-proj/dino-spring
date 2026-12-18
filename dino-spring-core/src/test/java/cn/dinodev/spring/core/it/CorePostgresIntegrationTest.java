// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.commons.context.DinoContextThreadLocalImpl;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.core.flyway.migration.V2_2__DinoSpringCore;
import cn.dinodev.spring.core.it.Fixtures.ItCategory;
import cn.dinodev.spring.core.it.Fixtures.ItCategoryService;
import cn.dinodev.spring.core.it.Fixtures.ItConfigService;
import cn.dinodev.spring.core.modules.appclient.AppClientRepository;
import cn.dinodev.spring.core.modules.iam.ActionGroupRepository;
import cn.dinodev.spring.core.modules.iam.IamService;
import cn.dinodev.spring.core.modules.iam.RoleEntity;
import cn.dinodev.spring.core.modules.iam.RoleRepository;
import cn.dinodev.spring.core.modules.wallet.WalletBillEntity;
import cn.dinodev.spring.core.modules.wallet.WalletService;
import cn.dinodev.spring.core.sys.dictionary.DictItemEntity;
import cn.dinodev.spring.core.sys.dictionary.DictItemRepository;
import cn.dinodev.spring.core.sys.dictionary.DictionaryService;
import cn.dinodev.spring.core.sys.tenant.TenantEntity;
import cn.dinodev.spring.core.sys.tenant.TenantRepository;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenRepository;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.MissingTenantException;

/**
 * core 在真实 PostgreSQL 上的集成测试：
 * {@code DINO_IT_PG_URL=jdbc:postgresql://127.0.0.1:55433/dino DINO_IT_PG_PASSWORD=test mvn test}。
 */
@SpringJUnitConfig(CoreItConfig.class)
@EnabledIfEnvironmentVariable(named = "DINO_IT_PG_URL", matches = ".+")
@DisplayName("core 集成测试（PostgreSQL）")
class CorePostgresIntegrationTest {

  @Autowired
  private TokenService tokenService;
  @Autowired
  private TokenRepository tokenRepository;
  @Autowired
  private IamService iamService;
  @Autowired
  private RoleRepository roleRepository;
  @Autowired
  private ActionGroupRepository actionGroupRepository;
  @Autowired
  private WalletService walletService;
  @Autowired
  private ItCategoryService categoryService;
  @Autowired
  private ItConfigService configService;
  @Autowired
  private DictItemRepository dictItemRepository;
  @Autowired
  private DictionaryService dictionaryService;
  @Autowired
  private TenantRepository tenantRepository;
  @Autowired
  private AppClientRepository appClientRepository;
  @Autowired
  private V2_2__DinoSpringCore migration;
  @Autowired
  private JdbcTemplate jdbc;

  @AfterEach
  void clearContext() {
    DinoContextThreadLocalImpl.setCurrentTenant(null);
  }

  private static TokenPrincaple princ(final String tenant, final String user) {
    final var p = new TokenPrincaple();
    p.setTenantId(tenant);
    p.setUserType("admin");
    p.setUserId(user);
    p.setPlt("web");
    p.setGuid("g1");
    return p;
  }

  private static void requestTenant(final String id) {
    final Tenant tenant = Mockito.mock(Tenant.class);
    Mockito.when(tenant.getId()).thenReturn(id);
    DinoContextThreadLocalImpl.setCurrentTenant(tenant);
  }

  @Test
  @DisplayName("Token：按主体租户存取，校验、刷新、清除；平台用户走系统作用域")
  void token() {
    jdbc.update("DELETE FROM sys_token");
    final var a = princ("ta", "u1");
    final var token = tokenService.genLoginToken(a, "secret");
    assertTrue(tokenService.checkLoginToken(a, token.getToken()));
    assertFalse(tokenService.checkLoginToken(princ("tb", "u1"), token.getToken()));
    final var refreshed = tokenService.refreshLoginToken(a, "secret", token.getRefreshToken()).orElseThrow();
    assertFalse(tokenService.checkLoginToken(a, token.getToken()), "old token invalid after refresh");
    assertTrue(tokenService.checkLoginToken(a, refreshed.getToken()));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sys_token WHERE tenant_id = 'ta'", Long.class));

    final var platform = princ(null, "root");
    final var pt = tokenService.genLoginToken(platform, "secret");
    assertTrue(tokenService.checkLoginToken(platform, pt.getToken()));

    tokenService.genLoginToken(princ("tb", "u1"), "secret");
    tokenService.clearUserTokenExcept("u1", "admin", refreshed.getToken());
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sys_token WHERE user_id = 'u1'", Long.class));
    tokenService.clearUserToken("u1", "admin");
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sys_token WHERE user_id = 'u1'", Long.class));
    tokenService.clearLoginToken(platform);
    assertEquals(0, DataScope.runAsSystem("it", () -> tokenRepository.count()));
  }

  @Test
  @DisplayName("IAM：授权去重、按租户隔离、分页、撤销全部角色；jsonb 权限列表")
  void iam() {
    jdbc.update("DELETE FROM iam_role; DELETE FROM iam_user_role");
    final Long roleId = DataScope.runAsTenant("ta", () -> {
      final var role = new RoleEntity();
      role.setCode("admin");
      role.setName("管理员");
      role.setPermissions(List.of("sys.iam:grant", "sys.user:read"));
      return roleRepository.insert(role).getId();
    });
    assertEquals(1, iamService.grantRoles("ta", "admin", "u1", List.of(roleId)));
    assertEquals(1, iamService.grantRoles("ta", "admin", "u1", List.of(roleId)));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM iam_user_role", Long.class), "no duplicate grant");
    requestTenant("ta");
    assertEquals(List.of("admin"), iamService.getUserRoles("ta", "admin", "u1"));
    requestTenant("tb");
    assertTrue(iamService.getUserRoles("tb", "admin", "u1").isEmpty(), "other tenant sees nothing");

    requestTenant("ta");
    assertEquals(List.of("sys.iam:grant", "sys.user:read"), iamService.getUserPermissions("ta", "admin", "u1"));
    assertEquals(1, iamService.listUserRoles("ta", "admin", "u1", PageRequest.of(0, 10)).getTotalElements());

    iamService.revokeUserRoles("ta", "admin", "u1");
    assertTrue(iamService.getUserRoles("ta", "admin", "u1").isEmpty(), "revokeUserRoles removes all roles");
  }

  @Test
  @DisplayName("钱包：开户、余额变更与乐观锁、锁定余额、账单分页")
  void wallet() {
    jdbc.update("DELETE FROM sys_wallet; DELETE FROM sys_wallet_bills");
    requestTenant("ta");
    final var account = walletService.getOrCreateAccountByOwner("ta", "owner1", () -> "cash");
    assertNotNull(account.getId());
    assertEquals(account.getId(), walletService.getOrCreateAccountByOwner("ta", "owner1", () -> "cash").getId());

    assertTrue(walletService.updateBalance("ta", account.getId(), 100L, new WalletBillEntity()));
    assertTrue(walletService.updateBalance("ta", account.getId(), -30L, new WalletBillEntity()));
    assertTrue(walletService.lockBalance("ta", account.getId(), 20L, new WalletBillEntity()));
    final var loaded = walletService.getById(account.getId());
    assertEquals(50L, loaded.getBalance());
    assertEquals(20L, loaded.getLockBalance());
    assertEquals(30L, loaded.getDisburse());
    assertEquals(3L, loaded.getVersion());
    assertEquals(3, walletService.listBills("ta", account.getId(), PageRequest.of(0, 2)).getTotalElements());

    requestTenant("tb");
    assertThrows(Exception.class, () -> walletService.updateBalance("tb", account.getId(), 1L,
        new WalletBillEntity()), "other tenant cannot touch the wallet");
  }

  @Test
  @DisplayName("分类树：子节点计数只统计同租户、有效节点")
  void category() {
    jdbc.update("DELETE FROM it_category");
    requestTenant("ta");
    final var root = new ItCategory();
    root.setName("根");
    root.setParentId(0L);
    categoryService.save(root);
    for (String name : List.of("a", "b")) {
      final var child = new ItCategory();
      child.setName(name);
      child.setParentId(root.getId());
      categoryService.save(child);
    }
    final var tree = categoryService.findCategory(0L, null);
    assertEquals(1, tree.size());
    assertEquals("根", tree.get(0).getLabel());
    assertEquals(2, tree.get(0).getChildCount());

    root.setName("根2");
    final var c = new ItCategory();
    c.setName("c");
    c.setParentId(root.getId());
    final var d = new ItCategory();
    d.setName("d");
    d.setParentId(root.getId());
    assertTrue(categoryService.saveBatch(List.of(root, c, d)));
    assertNotNull(c.getId());
    assertNotNull(d.getId());
    assertEquals("根2", categoryService.getById(root.getId()).getName());
    assertEquals(4, categoryService.findCategory(root.getId(), null).size());
  }

  @Test
  @DisplayName("配置：Scope 转换器存取、按组查询、更新不重复插入")
  void configuration() {
    jdbc.update("DELETE FROM it_config");
    requestTenant("ta");
    configService.saveProperty("app.name", Scope.DEFAULT.TENANT, null, "dino");
    configService.saveProperty("app.name", Scope.DEFAULT.TENANT, null, "dino2");
    configService.saveProperty("app.size", Scope.DEFAULT.TENANT, null, 3);
    assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM it_config", Long.class));
    assertEquals("tenant", jdbc.queryForObject("SELECT DISTINCT scope FROM it_config", String.class));
    assertEquals("dino2", configService.getProperty("app.name", Scope.DEFAULT.TENANT, null).getValue());
    assertEquals(2, configService.getGroupProperties("app", Scope.DEFAULT.TENANT, null).size());
  }

  @Test
  @DisplayName("字典、租户、应用绑定租户（跨实体 JOIN）、Flyway Java 迁移 insertAll")
  void misc() throws Exception {
    jdbc.update("DELETE FROM sys_dictionary_item; DELETE FROM sys_tenant; DELETE FROM iam_action_group");
    DataScope.runAsTenant("ta", () -> {
      for (int i = 2; i >= 1; i--) {
        final var item = new DictItemEntity();
        item.setKey("gender");
        item.setItemCode("c" + i);
        item.setOrderNum(i);
        dictItemRepository.insert(item);
      }
      assertEquals(List.of("c1", "c2"),
          dictionaryService.getKeyValueList("gender").stream().map(DictItemEntity::getItemCode).toList());
      assertEquals(2, dictItemRepository.deleteDictItems("gender"));
    });

    final var tenant = new TenantEntity();
    tenant.setId("ta");
    tenant.setCode("TA");
    tenant.setCustomDomain("ta.example.com");
    tenantRepository.insert(tenant);
    assertEquals("ta", tenantRepository.getByCode("TA").orElseThrow().getId());
    assertEquals("ta", tenantRepository.getByDomain("ta.example.com").orElseThrow().getId());
    jdbc.update("INSERT INTO sys_app_client_tenant_rel VALUES ('app1', 'ta')");
    assertEquals(List.of("ta"), appClientRepository.findBindTenants("app1").stream().map(TenantEntity::getId).toList());
    jdbc.update("DELETE FROM sys_app_client_tenant_rel");

    assertThrows(MissingTenantException.class, () -> dictItemRepository.listDictItems("gender"));
    migration.migrate(null);
    assertTrue(actionGroupRepository.count() > 0, "Flyway Java migration inserts action groups");
    assertTrue(iamService.getAllActionGroups("admin").stream().allMatch(g -> g.getActions() != null));
  }
}
