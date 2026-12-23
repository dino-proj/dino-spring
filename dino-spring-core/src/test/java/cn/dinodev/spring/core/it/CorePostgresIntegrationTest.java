// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import cn.dinodev.spring.core.sys.audit.AuditLogService;
import cn.dinodev.spring.core.sys.audit.AuditLogRepository;
import cn.dinodev.spring.core.sys.audit.AuditLogAspect;
import cn.dinodev.spring.core.annotion.AuditLog;
import cn.dinodev.spring.commons.utils.AsyncWorker;
import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.commons.context.DinoContextThreadLocalImpl;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.core.flyway.migration.V2_2__DinoSpringCore;
import cn.dinodev.spring.core.it.Fixtures.ItCategory;
import cn.dinodev.spring.core.it.Fixtures.ItCategoryService;
import cn.dinodev.spring.core.it.Fixtures.ItConfigRepository;
import cn.dinodev.spring.core.it.TenantEntities.DictItemEntity;
import cn.dinodev.spring.core.it.TenantEntities.RoleEntity;
import cn.dinodev.spring.core.it.TenantEntities.WalletBillEntity;
import cn.dinodev.spring.core.it.Fixtures.ItConfigService;
import cn.dinodev.spring.core.annotion.BindDict.DictFilds;
import cn.dinodev.spring.core.modules.appclient.AppClientRepository;
import cn.dinodev.spring.core.modules.iam.ActionGroupRepository;
import cn.dinodev.spring.core.modules.iam.IamService;

import cn.dinodev.spring.core.modules.iam.RoleRepository;
import cn.dinodev.spring.core.modules.login.config.LoginModuleProperties;

import cn.dinodev.spring.core.modules.wallet.WalletService;
import cn.dinodev.spring.core.sys.dictionary.DictItemEntityBase;
import cn.dinodev.spring.core.sys.dictionary.DictItemRepository;
import cn.dinodev.spring.core.sys.dictionary.DictItemVO;
import cn.dinodev.spring.core.sys.dictionary.DictionaryVO;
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
  private LoginModuleProperties loginModuleProperties;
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
  private AuditLogRepository auditLogRepository;
  @Autowired
  private ItConfigRepository configRepository;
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
  @DisplayName("Token：历史明文 token 继续有效；开启摘要入库后校验时转换且不延长有效期，摘要本身不能当作 token")
  void tokenStorageCompatibility() {
    jdbc.update("DELETE FROM sys_token");
    final var ta = princ("ta", "u2");
    final String id = tokenService.generateTokenId(ta);
    final String plain = "0123456789abcdef0123456789abcdef01234567";
    jdbc.update("INSERT INTO sys_token (id, tenant_id, user_id, user_type, token, refresh_token, expires_in, "
        + "refresh_expires_in, status, create_at, update_at) VALUES (?, 'ta', 'u2', 'admin', ?, ?, 3600, 7200, 'ok', "
        + "now(), now() - interval '10 minutes')", id, plain, "ref" + plain);
    final var before = jdbc.queryForObject("SELECT update_at FROM sys_token WHERE id = ?", java.sql.Timestamp.class, id);
    assertTrue(tokenService.checkLoginToken(ta, plain.toUpperCase(java.util.Locale.ROOT)));
    assertEquals(plain, jdbc.queryForObject("SELECT token FROM sys_token WHERE id = ?", String.class, id));

    loginModuleProperties.getToken().setStoreHashed(true);
    try {
      assertTrue(tokenService.checkLoginToken(ta, plain));
      final String stored = jdbc.queryForObject("SELECT token FROM sys_token WHERE id = ?", String.class, id);
      assertTrue(stored.startsWith("sha256:"), stored);
      assertEquals(before.getTime(), jdbc.queryForObject("SELECT update_at FROM sys_token WHERE id = ?",
          java.sql.Timestamp.class, id).getTime(), "expiry unchanged");
      assertTrue(tokenService.checkLoginToken(ta, plain));
      assertFalse(tokenService.checkLoginToken(ta, stored), "leaked digest is not a token");
      assertTrue(tokenService.findByToken(stored, "admin").isEmpty());
      assertEquals("u2", tokenService.findByToken(plain, "admin").orElseThrow().getUserId());
      assertTrue(tokenService.findByToken(plain, "other").isEmpty());

      final var refreshed = tokenService.refreshLoginToken(ta, "secret", "ref" + plain).orElseThrow();
      assertEquals(64, refreshed.getToken().length(), "response carries the plain token");
      assertTrue(tokenService.checkLoginToken(ta, refreshed.getToken()));
      assertFalse(tokenService.checkLoginToken(ta, plain));
      tokenService.clearUserTokenExcept("u2", "admin", refreshed.getToken());
      loginModuleProperties.getToken().setStoreHashed(false);
      assertTrue(tokenService.checkLoginToken(ta, refreshed.getToken()), "digest still accepted after switching back");
    } finally {
      loginModuleProperties.getToken().setStoreHashed(false);
    }
    jdbc.update("UPDATE sys_token SET update_at = now() - interval '3 hours'");
    assertTrue(tokenService.findByToken(plain, "admin").isEmpty());
  }

  @Test
  @DisplayName("刷新 Token：空的租户、设备、平台在登录与刷新时写法不同也能匹配；非空值必须一致")
  void refreshWithBlankVariants() {
    jdbc.update("DELETE FROM sys_token");
    final var login = princ("", "u1");
    login.setGuid("");
    final var token = tokenService.genLoginToken(login, "secret");

    assertTrue(tokenService.refreshLoginToken(princ(null, "u1"), "secret", token.getRefreshToken()).isEmpty(),
        "other device must not match");
    final var request = princ(null, "u1");
    request.setGuid(null);
    assertTrue(tokenService.refreshLoginToken(request, "secret", "wrong").isEmpty());
    final var refreshed = tokenService.refreshLoginToken(request, "secret", token.getRefreshToken()).orElseThrow();
    assertTrue(tokenService.checkLoginToken(login, refreshed.getToken()));
    assertFalse(tokenService.checkLoginToken(login, token.getToken()), "old token replaced");
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sys_token", Long.class));
  }

  @Test
  @DisplayName("审计日志：平台用户无租户、用户租户与当前租户不同时都能保存")
  void auditLog() {
    jdbc.update("DELETE FROM sys_auditlog");
    final var context = Mockito.mock(DinoContext.class);
    final User<?> user = Mockito.mock(User.class);
    Mockito.when(user.getUserType()).thenReturn(Mockito.mock(UserType.class));
    Mockito.doReturn(user).when(context).currentUser();
    final var factory = new AspectJProxyFactory(new Audited());
    factory.setProxyTargetClass(true);
    factory.addAspect(new AuditLogAspect(new AsyncWorker(), new AuditLogService(auditLogRepository), context));
    final Audited audited = factory.getProxy();
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest("POST", "/x")));
    try {
      audited.work();
      requestTenant("tb");
      audited.work();
      Mockito.when(user.getTenantId()).thenReturn("ta");
      audited.work();
    } finally {
      RequestContextHolder.resetRequestAttributes();
    }
    assertEquals(Arrays.asList(null, "tb", "ta"),
        jdbc.queryForList("SELECT tenant_id FROM sys_auditlog ORDER BY id", String.class));
  }

  static class Audited {
    @AuditLog(business = "biz", op = "work")
    public void work() {
      // 只用于触发切面
    }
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
    requestTenant("ta");
    assertEquals(1, iamService.grantRoles("admin", "u1", List.of(roleId)));
    assertEquals(1, iamService.grantRoles("admin", "u1", List.of(roleId)));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM iam_user_role", Long.class), "no duplicate grant");
    requestTenant("ta");
    assertEquals(List.of("admin"), iamService.getUserRoles("admin", "u1"));
    requestTenant("tb");
    assertTrue(iamService.getUserRoles("admin", "u1").isEmpty(), "other tenant sees nothing");

    requestTenant("ta");
    assertEquals(List.of("sys.iam:grant", "sys.user:read"), iamService.getUserPermissions("admin", "u1"));
    assertEquals(1, iamService.listUserRoles("admin", "u1", PageRequest.of(0, 10)).getTotalElements());

    assertEquals(0, iamService.revokeRoles("admin", "u1", List.of()));
    assertEquals(0, iamService.revokeRoles("admin", "u1", null));
    assertEquals(List.of("admin"), iamService.getUserRoles("admin", "u1"), "empty list revokes nothing");
    iamService.revokeUserRoles("admin", "u1");
    assertTrue(iamService.getUserRoles("admin", "u1").isEmpty(), "revokeUserRoles removes all roles");
  }

  @Test
  @DisplayName("钱包：开户、余额变更与乐观锁、锁定余额、账单分页")
  void wallet() {
    jdbc.update("DELETE FROM sys_wallet; DELETE FROM sys_wallet_bills");
    requestTenant("ta");
    final var account = walletService.getOrCreateAccountByOwner("owner1", () -> "cash");
    assertNotNull(account.getId());
    assertEquals(account.getId(), walletService.getOrCreateAccountByOwner("owner1", () -> "cash").getId());

    assertTrue(walletService.updateBalance(account.getId(), 100L, new WalletBillEntity()));
    assertTrue(walletService.updateBalance(account.getId(), -30L, new WalletBillEntity()));
    assertTrue(walletService.lockBalance(account.getId(), 20L, new WalletBillEntity()));
    final var loaded = walletService.getById(account.getId());
    assertEquals(50L, loaded.getBalance());
    assertEquals(20L, loaded.getLockBalance());
    assertEquals(30L, loaded.getDisburse());
    assertEquals(3L, loaded.getVersion());
    assertEquals(3, walletService.listBills(account.getId(), PageRequest.of(0, 2)).getTotalElements());

    requestTenant("tb");
    assertThrows(Exception.class, () -> walletService.updateBalance(account.getId(), 1L,
        new WalletBillEntity()), "other tenant cannot touch the wallet");

    DataScope.runAsSystem("it", () -> {
      assertThrows(MissingTenantException.class, () -> walletService.getOrCreateAccountByOwner("owner1", () -> "cash"));
      assertThrows(MissingTenantException.class, () -> iamService.grantRoles("admin", "u1", List.of(1L)));
      assertThrows(MissingTenantException.class,
          () -> configService.saveProperty("k", Scope.DEFAULT.TENANT, null, "v"), "would hit or create a foreign row");
      assertThrows(MissingTenantException.class,
          () -> configRepository.removeProperty("k", Scope.DEFAULT.TENANT, null));
    });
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
  @DisplayName("配置：用户级按 scopeValue 区分，互不覆盖，缺失时继承租户级")
  void configurationScopeValue() {
    jdbc.update("DELETE FROM it_config");
    requestTenant("ta");
    final var user = Scope.DEFAULT.USER;
    configService.saveProperty("ui.theme", user, "u1", "dark");
    configService.saveProperty("ui.theme", user, "u2", "light");
    configService.saveProperty("ui.theme", user, "u2", "blue");
    configService.saveProperty("ui.theme", Scope.DEFAULT.PAGE, "home", "page");
    assertEquals("dark", configService.getProperty("ui.theme", user, "u1").getValue());
    assertEquals("blue", configService.getProperty("ui.theme", user, "u2").getValue());
    assertNull(configService.getProperty("ui.theme", user, "u3"), "others' values are not visible");

    configService.saveProperty("ui.theme", Scope.DEFAULT.TENANT, "ta", "tenant");
    configService.saveProperty("ui.theme", Scope.DEFAULT.TENANT, null, "tenant2");
    assertEquals("tenant2", configService.getProperty("ui.theme", user, "u3").getValue());
    assertEquals("dark", configService.getGroupProperties("ui", user, "u1").get("theme").getValue());
    assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM it_config", Long.class));

    DataScope.runAsTenant("tb", () -> {
      assertNull(configService.getProperty("ui.theme", user, "u3"), "explicit scope wins over the request tenant");
    });
    configRepository.removeProperty("ui.theme", user, "u3");
    configRepository.removeProperty("ui.theme", user, "u1");
    assertEquals("tenant2", configService.getProperty("ui.theme", user, "u1").getValue());
    assertEquals("blue", configService.getProperty("ui.theme", user, "u2").getValue());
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

  private static DictItemVO dictItem(final String code, final String label) {
    final var item = new DictItemVO();
    item.setItemCode(code);
    item.setItemLabel(label);
    item.setOrderNum(code.charAt(0) - 'a');
    return item;
  }

  @Test
  @DisplayName("字典：连同字典项新增、按 item_code 同步、改 key、属性绑定")
  void dictionaryTree() {
    jdbc.update("DELETE FROM sys_dictionary; DELETE FROM sys_dictionary_item");
    final var dict = new DictionaryVO();
    dict.setKey("color");
    dict.setDescription("颜色");
    dict.setEditable(true);
    dict.setItems(List.of(dictItem("a", "红"), dictItem("b", "绿")));
    DataScope.runAsTenant("tb", () -> assertTrue(dictionaryService.addDictTree(dict)));
    DataScope.runAsTenant("ta", () -> {
      assertTrue(dictionaryService.createDictAndChildren(dict));
      assertThrows(RuntimeException.class, () -> dictionaryService.createDictAndChildren(dict), "duplicate key");
      final Long idOfA = dictItemRepository.getDictItem("color", "a").orElseThrow().getId();

      final var change = new DictionaryVO();
      change.setId(dict.getId());
      change.setKey("colour");
      change.setItems(List.of(dictItem("a", "赤"), dictItem("c", "蓝")));
      assertTrue(dictionaryService.updateDictAndChildren(change));
      final var items = dictionaryService.getKeyValueList("colour");
      assertEquals(List.of("赤", "蓝"), items.stream().map(DictItemEntityBase::getItemLabel).toList());
      assertEquals(idOfA, items.get(0).getId(), "existing item is updated in place");
      assertTrue(dictionaryService.getKeyValueList("color").isEmpty());
      final var stored = dictionaryService.getById(dict.getId());
      assertEquals("颜色", stored.getDescription(), "null fields are kept");
      assertTrue(stored.isEditable());

      change.setItems(List.of(dictItem("a", "x"), dictItem("a", "y")));
      assertThrows(RuntimeException.class, () -> dictionaryService.updateDictAndChildren(change), "duplicate code");
      assertEquals("赤", dictionaryService.getKeyValueList("colour").get(0).getItemLabel(), "rolled back");
      change.setItems(null);
      assertTrue(dictionaryService.updateDictAndChildren(change));
      assertEquals(2, dictionaryService.getKeyValueList("colour").size());

      final var known = new DictItemVO();
      known.setItemCode("c");
      final var unknown = new DictItemVO();
      unknown.setItemCode("z");
      dictionaryService.bindItemProperty(List.of(known, unknown), "colour", DictFilds.VALUE, "itemCode", "itemLabel");
      assertEquals("蓝", known.getItemLabel());
      assertNull(unknown.getItemLabel());
      dictionaryService.bindItemProperty(List.of(known), "colour", DictFilds.NAME, DictItemVO::getItemCode,
          DictItemVO::setItemIcon);
      assertEquals("c", known.getItemIcon());
      change.setId(-1L);
      assertFalse(dictionaryService.updateDictAndChildren(change));
    });
    DataScope.runAsTenant("tb", () -> assertEquals(2, dictionaryService.getKeyValueList("color").size()));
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
          dictionaryService.getKeyValueList("gender").stream().map(DictItemEntityBase::getItemCode).toList());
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
