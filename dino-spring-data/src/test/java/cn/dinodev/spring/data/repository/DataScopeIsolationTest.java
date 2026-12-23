// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import cn.dinodev.spring.commons.context.DinoContextThreadLocalImpl;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.page.Sort;
import cn.dinodev.spring.data.fixture.Account;
import cn.dinodev.spring.data.fixture.Ledger;
import cn.dinodev.spring.data.fixture.Note;
import cn.dinodev.spring.data.fixture.Profile;
import cn.dinodev.spring.data.fixture.Repositories.AccountRepository;
import cn.dinodev.spring.data.fixture.Repositories.BadRepository;
import cn.dinodev.spring.data.fixture.Repositories.LedgerRepository;
import cn.dinodev.spring.data.fixture.Repositories.NoteRepository;
import cn.dinodev.spring.data.fixture.Repositories.ProfileRepository;
import cn.dinodev.spring.data.fixture.TestDataConfig;
import cn.dinodev.spring.data.fixture.Tag;
import cn.dinodev.spring.data.repository.support.RepositoryContext;
import cn.dinodev.spring.data.repository.support.RepositoryProxies;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.MissingTenantException;
import cn.dinodev.sql.builder.SelectSqlBuilder;

@SpringJUnitConfig(TestDataConfig.class)
@DisplayName("数据作用域：租户隔离与逻辑删除")
class DataScopeIsolationTest {

  @Autowired
  private NoteRepository notes;

  @Autowired
  private AccountRepository accounts;

  @Autowired
  private LedgerRepository ledgers;

  @Autowired
  private ProfileRepository profiles;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private RepositoryContext ctx;

  private Note noteA;
  private Note noteB;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM t_note");
    jdbc.update("DELETE FROM t_account");
    noteA = DataScope.runAsTenant("ta", () -> notes.insert(new Note("same")));
    noteB = DataScope.runAsTenant("tb", () -> notes.insert(new Note("same")));
  }

  @Nested
  @DisplayName("行级租户")
  class RowTenant {

    @Test
    @DisplayName("没有租户上下文时访问租户实体直接失败")
    void failClosedWithoutTenant() {
      assertThrows(MissingTenantException.class, () -> notes.findAll());
      assertThrows(MissingTenantException.class, () -> notes.insert(new Note("x")));
      assertThrows(MissingTenantException.class, () -> notes.select());
      assertEquals(0, accounts.count(), "non-tenant entity needs no tenant");
    }

    @Test
    @DisplayName("插入自动写入当前租户，查询只看到本租户")
    void readIsolated() {
      assertEquals("ta", noteA.getTenantId());
      assertNotNull(noteA.getId());
      DataScope.runAsTenant("ta", () -> {
        assertEquals(List.of(noteA.getId()), notes.findAll().stream().map(Note::getId).toList());
        assertTrue(notes.findById(noteB.getId()).isEmpty());
        assertFalse(notes.existsById(noteB.getId()));
        assertTrue(notes.findAllById(List.of(noteA.getId(), noteB.getId())).stream()
            .allMatch(n -> "ta".equals(n.getTenantId())));
        assertEquals(1, notes.findByTitle("same").size());
        assertEquals(1, notes.findEither("same", "other").size(), "OR must not bypass tenant scope");
        assertEquals(1, notes.count());
      });
    }

    @Test
    @DisplayName("不能修改 / 删除其他租户的数据")
    void writeIsolated() {
      DataScope.runAsTenant("ta", () -> {
        noteB.setTitle("hacked");
        assertFalse(notes.update(noteB));
        assertFalse(notes.updateById(noteB.getId(), "title", "hacked"));
        assertEquals(0, notes.updateStatusByIds(List.of(noteB.getId()), "locked"));
        assertFalse(notes.deleteById(noteB.getId()));
        assertEquals(0, notes.execute(notes.hardDelete().eq("id", noteB.getId())));
      });
      final Note stored = DataScope.runAsTenant("tb", () -> notes.getById(noteB.getId()));
      assertEquals("same", stored.getTitle());
      assertEquals("ok", stored.getStatus());
    }

    @Test
    @DisplayName("插入其他租户的数据、修改租户列都被拒绝")
    void tenantColumnProtected() {
      final Note foreign = new Note("x");
      foreign.setTenantId("tb");
      DataScope.runAsTenant("ta", () -> {
        assertThrows(IllegalStateException.class, () -> notes.insert(foreign));
        assertThrows(IllegalArgumentException.class, () -> notes.updateById(noteA.getId(), "tenantId", "tb"));
        assertThrows(IllegalArgumentException.class, () -> notes.updateById(noteA.getId(), "nope", 1));
        assertThrows(IllegalArgumentException.class, () -> notes.insert().set("tenant_id", "tb"));
        assertThrows(IllegalStateException.class,
            () -> notes.execute(notes.update().set("\"tenant_id\"", "tb").eq("id", noteA.getId())));
        assertThrows(IllegalStateException.class,
            () -> notes.execute(notes.update().set("t_note.tenant_id", "tb").eq("id", noteA.getId())));
        assertThrows(IllegalStateException.class, () -> notes.execute(notes.update()
            .innerJoin("t_account", "a", "a.id", "t_note.title").set("a.balance", 0).eq("id", noteA.getId())));
        assertThrows(IllegalStateException.class, () -> notes.execute(notes.insert().set("id", noteB.getId())
            .set("title", "taken").onConflictDoUpdate(List.of("id"))));
      });
      assertEquals("tb", DataScope.runAsTenant("tb", () -> notes.getById(noteB.getId()).getTenantId()));
    }

    @Test
    @DisplayName("自行创建的构建器只能在系统作用域执行；系统作用域跨租户")
    void foreignBuilderAndSystemScope() {
      final SelectSqlBuilder raw = SelectSqlBuilder.create(notes.dialect(), "t_note");
      DataScope.runAsTenant("ta", () -> assertThrows(IllegalStateException.class, () -> notes.list(raw)));
      assertEquals(2, DataScope.runAsSystem("test: cross tenant", () -> notes.list(raw)).size());
      assertEquals(2, DataScope.runAsSystem("test: cross tenant", () -> notes.findAll()).size());
      final Note platform = DataScope.runAsSystem("test: platform row", () -> notes.insert(new Note("platform")));
      assertEquals(null, platform.getTenantId(), "system scope keeps the entity tenant");
      DataScope.runAsTenant("ta", () -> assertTrue(notes.findById(platform.getId()).isEmpty()));
      assertThrows(IllegalArgumentException.class, () -> DataScope.runAsSystem(" ", () -> 1));
    }

    @Test
    @DisplayName("默认使用请求上下文中的租户")
    void requestContextTenant() {
      final Tenant tenant = org.mockito.Mockito.mock(Tenant.class);
      org.mockito.Mockito.when(tenant.getId()).thenReturn("tb");
      DinoContextThreadLocalImpl.setCurrentTenant(tenant);
      try {
        assertEquals(List.of(noteB.getId()), notes.findAll().stream().map(Note::getId).toList());
        assertEquals("ta", DataScope.runAsTenant("ta", () -> notes.findAll().get(0).getTenantId()));
      } finally {
        DinoContextThreadLocalImpl.setCurrentTenant(null);
      }
    }

    @Test
    @DisplayName("作用域跨线程传播")
    void propagation() throws Exception {
      final java.util.concurrent.Callable<Long> task = DataScope.runAsTenant("ta",
          () -> DataScope.wrap(() -> notes.count()));
      final var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
      try {
        assertEquals(1L, pool.submit(task).get());
      } finally {
        pool.shutdown();
      }
    }
  }

  @Nested
  @DisplayName("逻辑删除")
  class LogicalDeletion {

    @Test
    @DisplayName("删除改为更新状态，默认查询过滤，withDeleted 可查询且仍受租户限制")
    void softDelete() {
      DataScope.runAsTenant("ta", () -> {
        assertTrue(notes.deleteById(noteA.getId()));
        assertTrue(notes.findById(noteA.getId()).isEmpty());
        assertEquals(0, notes.count());
        assertFalse(notes.update(noteA), "deleted rows are not updatable by default");
        final Note deleted = notes.withDeleted().findById(noteA.getId()).orElseThrow();
        assertEquals("deleted", deleted.getStatus());
        assertTrue(notes.withDeleted().findById(noteB.getId()).isEmpty(), "withDeleted keeps tenant scope");
        assertEquals(1, notes.withDeleted().count());
      });
      assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM t_note WHERE id = ?", Long.class, noteA.getId()));
    }

    @Test
    @DisplayName("deleteWhere 空条件被拒绝")
    void deleteWhereRequiresCondition() {
      DataScope.runAsTenant("ta",
          () -> assertThrows(IllegalStateException.class, () -> notes.deleteWhere(w -> w.eqIfNotNull("title", null))));
    }
  }

  @Nested
  @DisplayName("表级 / Schema 级租户")
  class PhysicalTenant {

    @Test
    @DisplayName("表级租户写入各自的物理表")
    void tablePerTenant() {
      final Ledger ledger = new Ledger();
      ledger.setAmount(10L);
      DataScope.runAsTenant("ta", () -> ledgers.insert(ledger));
      assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM t_ledger_ta", Long.class));
      assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM t_ledger_tb", Long.class));
      assertEquals(0, DataScope.runAsTenant("tb", () -> ledgers.count()));
      assertThrows(MissingTenantException.class, () -> ledgers.count());
      assertThrows(MissingTenantException.class, () -> DataScope.runAsSystem("test", () -> ledgers.count()));
      assertThrows(IllegalArgumentException.class, () -> DataScope.runAsTenant("a\"; drop", () -> ledgers.count()));
    }

    @Test
    @DisplayName("Schema 级租户访问各自的 schema")
    void schemaPerTenant() {
      final Profile profile = new Profile();
      profile.setNick("n");
      DataScope.runAsTenant("tb", () -> profiles.insert(profile));
      assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM tb.t_profile", Long.class));
      assertEquals(0, DataScope.runAsTenant("ta", () -> profiles.count()));
      assertEquals("n", DataScope.runAsTenant("tb", () -> profiles.getById(profile.getId()).getNick()));
    }
  }

  @Nested
  @DisplayName("JOIN / 子查询引入的租户表")
  class JoinedTenantTables {

    private void account(final String id) {
      final Account account = new Account();
      account.setId(id);
      account.setBalance(1L);
      accounts.insert(account);
    }

    @Test
    @DisplayName("连接租户表而没有租户条件时拒绝执行，查询、计数、分页、修改一致")
    void unscopedJoinRejected() {
      account("x");
      DataScope.runAsTenant("ta", () -> {
        final var joined = notes.select("t").crossJoin("t_note", "o").column("o.title");
        assertThrows(IllegalStateException.class, () -> notes.queryList(joined, String.class));
        assertThrows(IllegalStateException.class, () -> notes.queryFirst(joined, String.class));
        assertThrows(IllegalStateException.class, () -> notes.count(joined));
        assertThrows(IllegalStateException.class, () -> notes.page(joined, PageRequest.of(0, 1)));
        final var raw = SelectSqlBuilder.create(notes.dialect(), "t_note");
        assertThrows(IllegalStateException.class,
            () -> notes.list(notes.select("t").innerJoinRaw(raw, "o", "1 = 1")));
        assertThrows(IllegalStateException.class,
            () -> accounts.count(accounts.select("a").existsRaw("SELECT 1 FROM t_note n WHERE n.title = a.id")));
        assertThrows(IllegalStateException.class, () -> accounts.execute(
            accounts.update().set("balance", 0).existsRaw("SELECT 1 FROM t_note n WHERE n.title = 'same'")));
        assertThrows(IllegalStateException.class,
            () -> accounts.queryList(accounts.select("a").crossJoin("t_ledger_tb", "l"), Map.class));
        assertThrows(IllegalStateException.class,
            () -> accounts.queryList(accounts.select("a").crossJoin("tb.t_profile", "p"), Map.class));
      });
      assertThrows(MissingTenantException.class,
          () -> accounts.queryList(accounts.select("a").crossJoin("t_note", "o"), Map.class));
      assertEquals(2, DataScope.runAsSystem("test: cross tenant join",
          () -> accounts.count(accounts.select("a").crossJoin("t_note", "o"))));
    }

    @Test
    @DisplayName("带租户条件的连接与 selectFrom 子查询可正常执行，且只返回本租户数据")
    void scopedJoinAllowed() {
      account("x");
      DataScope.runAsTenant("ta", () -> {
        assertEquals(List.of(noteA.getId()), notes.queryList(notes.select("t")
            .leftJoinRaw("t_note", "o", "o.title = t.title AND o.tenant_id = t.tenant_id").column("o.id"), Long.class));
        assertEquals(1, accounts.count(accounts.select("a")
            .innerJoinRaw(accounts.selectFrom(Note.class, null), "o", "1 = 1")));
        assertEquals(1, accounts.count(accounts.select("a").crossJoin("t_note", "o").eq("o.tenant_id", "ta")));
        assertEquals(0, accounts.count(accounts.select("a").crossJoin("t_ledger_ta", "l")));
        assertEquals(0, accounts.count(accounts.select("a").crossJoin("ta.t_profile", "p")));
      });
    }

    private void check(final String sql, final Object... params) {
      DataScope.runAsTenant("ta", () -> cn.dinodev.spring.data.scope.ScopedSqlGuard.check(sql, List.of(params),
          cn.dinodev.spring.data.scope.TenantNaming.defaults(), null));
    }

    @Test
    @DisplayName("受限的语法形式")
    void acceptedForms() {
      for (String sql : List.of(
          "SELECT t_note FROM t_account WHERE id = 'FROM t_note' -- FROM t_note",
          "SELECT * FROM \"T_NOTE\" WHERE \"tenant_id\" = 'ta'",
          "SELECT * FROM t_account a, t_note n WHERE (n.tenant_id = 'ta' AND n.id = 1) AND (a.id = 'x' OR a.id = 'y')",
          "SELECT * FROM t_note t LEFT JOIN t_note o ON LEFT(o.title, 1) = 'x' AND o.tenant_id = t.tenant_id "
              + "WHERE t.tenant_id = 'ta'",
          "SELECT * FROM t_account a LEFT JOIN (t_note n JOIN t_account b ON b.id = n.title) ON n.tenant_id = 'ta'",
          "SELECT * FROM t_note t WHERE t.tenant_id = 'ta' AND EXISTS "
              + "(SELECT 1 FROM t_note o WHERE o.tenant_id = t.tenant_id)",
          "WITH t_note AS (SELECT * FROM t_account) SELECT * FROM t_note",
          "SELECT id FROM t_note WHERE tenant_id = 'ta' UNION (SELECT id FROM t_note WHERE tenant_id = 'ta')",
          "SELECT EXTRACT(YEAR FROM create_at) FROM t_account WHERE id IS DISTINCT FROM t_note")) {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> check(sql), sql);
      }
      check("SELECT * FROM t_account WHERE id = ? AND data ?? 'k' AND EXISTS (SELECT 1 FROM t_note WHERE tenant_id = ?)",
          "x", "ta");
    }

    @Test
    @DisplayName("未受限的语法形式：其他租户的值、OR、外连接保留侧、CTE 内部、UNION 分支、嵌套子查询")
    void rejectedForms() {
      for (String sql : List.of(
          "SELECT * FROM t_note WHERE tenant_id = 'tb'",
          "SELECT * FROM t_note WHERE tenant_id <> 'ta'",
          "SELECT * FROM t_note WHERE NOT (tenant_id = 'ta')",
          "SELECT * FROM t_note WHERE tenant_id = 'ta' OR 1 = 1",
          "SELECT * FROM t_note WHERE (tenant_id = 'ta' OR 1 = 1) AND id = 1",
          "SELECT * FROM t_note WHERE CASE WHEN 1 = 0 AND tenant_id = 'ta' AND 1 = 1 THEN FALSE ELSE TRUE END",
          "SELECT * FROM t_account a, t_note",
          "SELECT * FROM t_note t JOIN t_note o ON o.tenant_id = o.tenant_id WHERE t.tenant_id = 'ta'",
          "SELECT * FROM t_note t JOIN t_note o ON o.title = t.title WHERE t.tenant_id = 'ta'",
          "SELECT * FROM t_note o LEFT JOIN t_account a ON o.tenant_id = 'ta'",
          "SELECT * FROM t_account a RIGHT JOIN t_note o ON o.tenant_id = 'ta'",
          "SELECT * FROM t_account a FULL JOIN t_note o ON o.tenant_id = 'ta'",
          "WITH t_note AS (SELECT * FROM t_note) SELECT * FROM t_note",
          "SELECT id FROM t_note WHERE tenant_id = 'ta' UNION SELECT id FROM t_note",
          "SELECT * FROM t_account WHERE id IN (SELECT title FROM (SELECT * FROM public.t_note) x)",
          "SELECT (SELECT max(title) FROM t_note), id FROM t_account",
          "UPDATE t_account SET balance = 0 FROM t_note n WHERE n.title = id",
          "DELETE FROM t_account USING t_note n WHERE n.title = id",
          "SELECT * FROM t_ledger",
          "SELECT * FROM t_profile")) {
        assertThrows(IllegalStateException.class, () -> check(sql), sql);
      }
      assertThrows(IllegalStateException.class,
          () -> check("SELECT * FROM t_note WHERE title = ? AND tenant_id = ?", "ta", "tb"));
    }
  }

  @Nested
  @DisplayName("原生 SQL")
  class NativeSql {

    private void account(final String id, final long balance) {
      final Account account = new Account();
      account.setId(id);
      account.setBalance(balance);
      accounts.insert(account);
    }

    @Test
    @DisplayName("非租户实体：命名参数、集合展开、实体与单列映射、单值多于一条报错")
    void nonTenantEntity() {
      account("n1", 10L);
      account("n2", 20L);
      account("n3", 30L);
      final String byIds = "SELECT * FROM t_account WHERE id IN (:ids) AND balance >= :min ORDER BY id";
      assertEquals(List.of("n2", "n3"), accounts.nativeQuery(byIds, Map.of("ids", List.of("n1", "n2", "n3"), "min", 15L),
          Account.class).stream().map(Account::getId).toList());
      assertEquals(Long.valueOf(60L),
          accounts.nativeQueryOne("SELECT SUM(balance) FROM t_account", null, Long.class).orElseThrow());
      assertThrows(org.springframework.dao.IncorrectResultSizeDataAccessException.class,
          () -> accounts.nativeQueryOne("SELECT id FROM t_account", Map.of(), String.class));
      assertEquals(1, accounts.nativeUpdate("UPDATE t_account SET balance = balance + :delta WHERE id = :id",
          Map.of("delta", 5L, "id", "n1")));
      assertEquals(15L, accounts.getById("n1").getBalance());
      assertEquals(List.of("n1:15", "n2:20"), accounts.nativeQuery(
          "SELECT id, balance FROM t_account WHERE balance < :max ORDER BY id", Map.of("max", 25L),
          (rs, i) -> rs.getString("id") + ":" + rs.getLong("balance")));
    }

    @Test
    @DisplayName("SqlParameterValue 原样绑定：带类型的 null 可用于数据库无法推断类型的位置")
    void typedNullParameter() {
      account("t1", 10L);
      account("t2", 20L);
      final String sql = "SELECT id FROM t_account WHERE CAST(:id AS VARCHAR) IS NULL OR id = :id ORDER BY id";
      assertEquals(List.of("t1", "t2"),
          accounts.nativeQuery(sql, NativeParams.of("id", NativeParams.typed(null, String.class)), String.class));
      assertEquals(List.of("t1"),
          accounts.nativeQuery(sql, NativeParams.of("id", NativeParams.typed("t1", String.class)), String.class));
      assertThrows(IllegalArgumentException.class, () -> NativeParams.of("id"));
      assertThrows(IllegalArgumentException.class, () -> NativeParams.of(1, "x"));
      assertThrows(IllegalArgumentException.class, () -> NativeParams.typed(null, java.util.UUID.class));
      assertEquals(java.sql.Types.OTHER, ((org.springframework.jdbc.core.SqlParameterValue)
          NativeParams.typed(null, java.sql.Types.OTHER)).getSqlType());
      assertEquals(List.of("t2"), accounts.nativeQuery("SELECT id FROM t_account WHERE id = :id",
          Map.of("id", new org.springframework.jdbc.core.SqlParameterValue(java.sql.Types.VARCHAR, "t2")), String.class));
    }

    @Test
    @DisplayName("java.util.Date 结果：date 列返回 Timestamp（与 Spring JdbcUtils 一致，避免 java.sql.Date 的 toInstant 异常）")
    void dateColumnAsUtilDate() {
      final java.util.Date day = accounts.nativeQueryOne("SELECT CAST('2026-03-03' AS DATE)", null,
          java.util.Date.class).orElseThrow();
      assertEquals(java.sql.Timestamp.class, day.getClass());
      assertEquals(java.time.LocalDate.of(2026, 3, 3),
          day.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate());
    }

    @Test
    @DisplayName("非租户仓库的原生 SQL 引用租户表（行级 / 表级 / schema 级）时必须在系统作用域执行")
    void nonTenantRepositoryReferencingTenantTables() {
      for (String sql : List.of("SELECT * FROM t_note", "SELECT a.id FROM t_account a JOIN T_NOTE n ON n.id = 1",
          "SELECT * FROM t_ledger_ta", "SELECT * FROM ta.t_profile", "SELECT * FROM \"t_note\"")) {
        assertThrows(IllegalStateException.class, () -> accounts.nativeQuery(sql, Map.of(), Map.class), sql);
      }
      assertEquals(List.of(), DataScope.runAsSystem("test: native tenant table",
          () -> accounts.nativeQuery("SELECT id FROM t_note WHERE 1 = 0", Map.of(), Long.class)));
      account("g1", 1L);
      assertEquals(List.of("g1"), accounts.nativeQuery("""
          SELECT id FROM t_account -- t_note
          WHERE id <> 't_note' /* t_ledger_x */ AND id = :id""", Map.of("id", "g1"), String.class));
    }

    /** record 投影：组件按下划线列名匹配，缺少的列为 null / 默认值。 */
    record AccountView(String id, long balance, Long versionNo, long missingCount) {
    }

    @Test
    @DisplayName("record 结果：构建器与原生 SQL 都按组件名映射列")
    void recordResults() {
      account("r1", 7L);
      final AccountView view = accounts.getOne(accounts.select().columns("id", "balance").eq("id", "r1"),
          AccountView.class);
      assertEquals(new AccountView("r1", 7L, null, 0L), view);
      assertEquals(List.of(new AccountView("r1", 7L, 3L, 0L)), accounts.nativeQuery(
          "SELECT id, balance, 3 AS version_no FROM t_account WHERE id = :id", Map.of("id", "r1"), AccountView.class));
    }

    @Test
    @DisplayName("@GeneratedValue(IDENTITY) 的 String 主键由数据库生成并回写；空字符串视为未指定")
    void databaseGeneratedStringId() {
      final var tags = RepositoryProxies.create(cn.dinodev.spring.data.fixture.Repositories.TagRepository.class, ctx);
      final var single = new cn.dinodev.spring.data.fixture.Tag();
      single.setName("a");
      tags.insert(single);
      assertEquals(36, single.getId().length());
      final var empty = new cn.dinodev.spring.data.fixture.Tag();
      empty.setId("");
      empty.setName("b");
      final var batch = new cn.dinodev.spring.data.fixture.Tag();
      batch.setName("c");
      tags.insertAll(List.of(empty, batch));
      assertEquals(36, empty.getId().length());
      assertEquals(36, batch.getId().length());
      assertEquals("b", tags.getById(empty.getId()).getName());
    }

    @Test
    @DisplayName("@GeneratedValue 的 String 主键：为空时插入生成 UUID，已指定的保留")
    void uuidIdGeneratedOnInsert() {
      final Account generated = new Account();
      generated.setBalance(1L);
      accounts.insert(generated);
      assertEquals(36, generated.getId().length());
      assertEquals(7, java.util.UUID.fromString(generated.getId()).version());
      assertNotNull(accounts.getById(generated.getId()));
      final Account empty = new Account();
      empty.setId("");
      empty.setBalance(2L);
      accounts.insertAll(List.of(empty));
      assertEquals(36, empty.getId().length());
      account("given", 3L);
      assertNotNull(accounts.getById("given"));
    }

    @Test
    @DisplayName("Versioned 实体插入时版本为空则置 0，可直接继续更新")
    void versionInitializedOnInsert() {
      final Account single = new Account();
      single.setBalance(1L);
      accounts.insert(single);
      final Account batch = new Account();
      batch.setBalance(1L);
      accounts.insertAll(List.of(batch));
      for (Account account : List.of(single, batch)) {
        assertEquals(0L, account.getVersion());
        assertEquals(0L, accounts.getById(account.getId()).getVersion());
        account.setBalance(2L);
        assertTrue(accounts.update(account));
        assertEquals(1L, accounts.getById(account.getId()).getVersion());
      }
    }

    @Test
    @DisplayName("历史数据的版本为 NULL 时视为 0：三种更新方式都能成功，且仍能检测冲突")
    void nullVersionIsZero() {
      final Account account = new Account();
      account.setBalance(1L);
      accounts.insert(account);
      final String id = account.getId();
      final Runnable reset = () -> jdbc.update("UPDATE t_account SET version = NULL WHERE id = ?", id);

      reset.run();
      assertTrue(accounts.update(accounts.findById(id).orElseThrow()));
      reset.run();
      assertTrue(accounts.update(accounts.list(accounts.select().eq("id", id)).get(0)));
      reset.run();
      assertTrue(accounts.updateByIdWithVersion(id, Map.of("balance", 5L), null));
      assertEquals(1L, accounts.getById(id).getVersion());
      assertFalse(accounts.updateByIdWithVersion(id, Map.of("balance", 6L), null), "version is 1 now");
    }

    @Test
    @DisplayName("findOne / queryOne / getOne 严格唯一（多于一条抛异常），findFirst / queryFirst / getFirst 取第一条")
    void oneIsStrictFirstTakesFirst() {
      account("o2", 20L);
      account("o1", 10L);
      final var exception = org.springframework.dao.IncorrectResultSizeDataAccessException.class;
      assertThrows(exception, () -> accounts.findOne(accounts.select()));
      assertThrows(exception, () -> accounts.getOne(accounts.select().columns("balance"), Long.class));
      assertEquals("o1", accounts.getOne(accounts.select().eq("id", "o1")).getId());
      assertEquals("o1", accounts.getFirst(accounts.select().orderByAsc("id")).getId());
      assertEquals(Long.valueOf(20L), accounts.getFirst(accounts.select().columns("balance").orderByDesc("balance"),
          Long.class));
      assertNull(accounts.getOne(accounts.select().eq("id", "none")));
      assertNull(accounts.getFirst(accounts.select().eq("id", "none")));
      assertTrue(accounts.findOne(accounts.select().eq("id", "none")).isEmpty());
      assertTrue(accounts.findFirst(accounts.select().eq("id", "none")).isEmpty());
      assertThrows(cn.dinodev.spring.data.scope.MissingTenantException.class, () -> notes.getFirst(notes.select()));
    }

    @Test
    @DisplayName("@NativeQuery：列表 / Optional / 单值 / 简单类型 / 集合展开 / 修改语句；租户表同样受防护")
    void declarativeNativeQuery() {
      account("q1", 10L);
      account("q2", 20L);
      assertEquals(List.of("q2"), accounts.nativeByMinBalance(15L).stream().map(Account::getId).toList());
      assertEquals("q1", accounts.nativeFindById("q1").orElseThrow().getId());
      assertTrue(accounts.nativeFindById("none").isEmpty());
      assertNull(accounts.nativeGetById("none"));
      assertEquals(2L, accounts.nativeCount());
      assertEquals(List.of(10L, 20L), accounts.nativeBalances(List.of("q1", "q2")));
      assertEquals(1, accounts.nativeAddBalance("q1", 5L));
      assertEquals(15L, accounts.getById("q1").getBalance());
      assertThrows(IllegalStateException.class, accounts::nativeNoteTitles);
      assertNotNull(DataScope.runAsSystem("test: native note titles", accounts::nativeNoteTitles));
    }

    @Test
    @DisplayName("租户实体：只能在系统作用域执行，租户上下文中也不行")
    void tenantEntityRequiresSystemScope() {
      final String sql = "SELECT * FROM t_note";
      assertThrows(IllegalStateException.class, () -> notes.nativeQuery(sql, Map.of(), Note.class));
      DataScope.runAsTenant("ta", () -> {
        assertThrows(IllegalStateException.class, () -> notes.nativeQuery(sql, Map.of(), Note.class));
        assertThrows(IllegalStateException.class, () -> notes.nativeQuery(sql, Map.of(), (rs, i) -> rs.getLong(1)));
        assertThrows(IllegalStateException.class,
            () -> notes.nativeUpdate("UPDATE t_note SET title = 'x'", Map.of()));
      });
      assertEquals(2, DataScope.runAsSystem("test: native cross tenant",
          () -> notes.nativeQuery(sql, Map.of(), Note.class)).size());
      DataScope.runAsTenant("ta", () -> assertThrows(IllegalStateException.class,
          () -> ledgers.nativeQuery("SELECT 1", Map.of(), Long.class)));
    }
  }

  @Nested
  @DisplayName("映射与仓库")
  class Mapping {

    @Test
    @DisplayName("JSON 列、枚举、保留字列、Transient 字段")
    void columns() {
      final Note note = new Note("json");
      note.setTags(List.of("a", "b"));
      note.setLevel(Note.Level.HIGH);
      note.setOrder(3);
      note.setIgnored("x");
      note.setExtra("plain text");
      final Note loaded = DataScope.runAsTenant("ta", () -> notes.getById(notes.insert(note).getId()));
      assertEquals(List.of("a", "b"), loaded.getTags());
      assertEquals(Note.Level.HIGH, loaded.getLevel());
      assertEquals(3, loaded.getOrder());
      assertEquals("plain text", loaded.getExtra(), "Object JSON field holding a string is serialized as JSON");
      assertEquals(null, loaded.getIgnored());
      assertNotNull(loaded.getCreateAt());
    }

    @Test
    @DisplayName("注册了字符串转换器的枚举按转换器写入与查询")
    void convertedEnum() {
      final Note note = new Note("graded");
      note.setGrade(Note.Grade.HIGH);
      DataScope.runAsTenant("ta", () -> notes.insert(note));
      assertEquals("g_high", jdbc.queryForObject("SELECT grade FROM t_note WHERE id = ?", String.class, note.getId()));
      DataScope.runAsTenant("ta", () -> {
        assertEquals(Note.Grade.HIGH, notes.getById(note.getId()).getGrade());
        assertEquals(1, notes.list(notes.select().eq("grade", Note.Grade.HIGH)).size());
      });
    }

    @Test
    @DisplayName("updateById 接受列名形式的 update_at")
    void updateByColumnName() {
      final java.util.Date at = new java.util.Date(0);
      DataScope.runAsTenant("ta", () -> assertTrue(notes.updateById(noteA.getId(),
          Map.of("update_at", at, "title", "renamed"))));
      assertEquals("renamed", DataScope.runAsTenant("ta", () -> notes.getById(noteA.getId()).getTitle()));
    }

    @Test
    @DisplayName("乐观锁")
    void optimisticLock() {
      final Account account = new Account();
      account.setId("acc1");
      account.setBalance(10L);
      account.setVersion(1L);
      accounts.insert(account);
      account.setBalance(20L);
      assertTrue(accounts.update(account));
      assertEquals(2L, account.getVersion());
      account.setVersion(1L);
      assertThrows(OptimisticLockingFailureException.class, () -> accounts.update(account));
      assertTrue(accounts.updateByIdWithVersion("acc1", Map.of("balance", 30L), 2L));
      assertFalse(accounts.updateByIdWithVersion("acc1", Map.of("balance", 40L), 2L));
      assertEquals(30L, accounts.getById("acc1").getBalance());
    }

    @Test
    @DisplayName("分页与排序：属性映射为列，非法排序字段被拒绝")
    void paging() {
      DataScope.runAsTenant("ta", () -> {
        notes.insert(new Note("b"));
        notes.insert(new Note("c"));
        final var page = notes.findAll(PageRequest.of(0, 2, Sort.desc("title")));
        assertEquals(3, page.getTotalElements());
        assertEquals(List.of("same", "c"), page.getContent().stream().map(Note::getTitle).toList());
        assertThrows(IllegalArgumentException.class,
            () -> notes.findAll(PageRequest.of(0, 2, Sort.asc("title; DROP TABLE t_note"))));
        final Map<String, Long> ids = notes.queryForMap(notes.select().columns("title", "id"), "title", String.class,
            "id", Long.class);
        assertEquals(noteA.getId(), ids.get("same"));
        assertEquals(3, ids.size());
      });
    }

    @Test
    @DisplayName("批量插入：按列组合分组批处理，主键按顺序回写，租户与审计字段自动填充")
    void insertAllBatch() {
      final List<Note> batch = new java.util.ArrayList<>();
      for (int i = 0; i < 7; i++) {
        final Note note = new Note("batch" + i);
        if (i % 2 == 0) {
          note.setOrder(i);
          note.setTags(List.of("t" + i));
        }
        batch.add(note);
      }
      DataScope.runAsTenant("ta", () -> notes.insertAll(batch));
      assertTrue(batch.stream().allMatch(n -> n.getId() != null && "ta".equals(n.getTenantId())));
      assertEquals(7, batch.stream().map(Note::getId).distinct().count());
      DataScope.runAsTenant("ta", () -> {
        for (Note expected : batch) {
          final Note loaded = notes.getById(expected.getId());
          assertEquals(expected.getTitle(), loaded.getTitle(), "generated id written back in order");
          assertEquals(expected.getOrder(), loaded.getOrder());
          assertEquals(expected.getTags(), loaded.getTags());
          assertNotNull(loaded.getCreateAt());
        }
      });
      final Account withId = new Account();
      withId.setId("batch-acc");
      withId.setBalance(1L);
      withId.setVersion(0L);
      accounts.insertAll(List.of(withId));
      assertEquals(1L, accounts.getById("batch-acc").getBalance());
    }

    @Test
    @DisplayName("分页：不满一页时不再单独 count，总数仍然正确")
    void pageTotals() {
      DataScope.runAsTenant("ta", () -> {
        for (int i = 0; i < 4; i++) {
          notes.insert(new Note("p" + i));
        }
        assertEquals(5, notes.findAll(PageRequest.of(0, 10)).getTotalElements());
        assertEquals(5, notes.findAll(PageRequest.of(0, 2)).getTotalElements());
        final var last = notes.findAll(PageRequest.of(2, 2));
        assertEquals(1, last.getContent().size());
        assertEquals(5, last.getTotalElements());
        final var beyond = notes.findAll(PageRequest.of(5, 2));
        assertTrue(beyond.getContent().isEmpty());
        assertEquals(5, beyond.getTotalElements());
      });
    }

    @Test
    @DisplayName("仓库接口中的抽象方法在创建时被拒绝；@NativeQuery 占位符或返回类型不合法同样被拒绝")
    void abstractMethodsRejected() {
      assertThrows(IllegalStateException.class, () -> RepositoryProxies.create(BadRepository.class, ctx));
      assertThrows(IllegalStateException.class, () -> RepositoryProxies.create(
          cn.dinodev.spring.data.fixture.Repositories.BadNativeRepository.class, ctx));
      assertThrows(IllegalStateException.class, () -> RepositoryProxies.create(
          cn.dinodev.spring.data.fixture.Repositories.BadNativeUpdateRepository.class, ctx));
      assertNotNull(RepositoryProxies.create(
          cn.dinodev.spring.data.fixture.Repositories.ReturningNativeRepository.class, ctx));
    }
  }

  @Test
  @DisplayName("插入时的空值列：默认省略并使用数据库默认值，insertNullColumns 时显式写入 NULL")
  void insertNullColumns() {
    jdbc.update("DELETE FROM t_tag");
    final var explicitNull = new RepositoryContext(jdbc, ctx.dialect(), ctx.codec(), ctx.tenantNaming(),
        ctx.idGenerator(), true);
    for (final var context : List.of(ctx, explicitNull)) {
      final var single = new Tag();
      single.setName("single");
      final var repo = context.repositoryFor(Tag.class);
      assertNotNull(repo.insert(single).getId(), "generated key must still be omitted from the insert");
      final var batch = new Tag();
      batch.setName("batch");
      repo.insertAll(List.of(batch));
      final String expected = context == explicitNull ? null : "none";
      for (final var name : List.of("single", "batch")) {
        assertEquals(expected, jdbc.queryForObject("SELECT label FROM t_tag WHERE name = ?", String.class, name));
      }
      jdbc.update("DELETE FROM t_tag");
    }
  }

  @Test
  @DisplayName("列为 NULL：按主键与原生 SQL 读取实体时保留字段默认值，构建器查询返回 null")
  void entityKeepsFieldDefaultForNullColumn() {
    jdbc.update("DELETE FROM t_tag");
    jdbc.update("INSERT INTO t_tag(id, name, color) VALUES ('t1', 'x', NULL)");
    final var repo = ctx.repositoryFor(Tag.class);
    assertEquals("red", repo.findById("t1").orElseThrow().getColor());
    assertEquals("red", repo.nativeQuery("SELECT * FROM t_tag", java.util.Map.of(), Tag.class).get(0).getColor());
    assertNull(repo.list(repo.select()).get(0).getColor());
    jdbc.update("DELETE FROM t_tag");
  }

  @Test
  @DisplayName("主键为 null 按参数错误处理")
  void nullIdIsIllegalArgument() {
    assertThrows(IllegalArgumentException.class, () -> accounts.findById(null));
  }
}
