// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.page.Sort;
import cn.dinodev.spring.data.fixture.Account;
import cn.dinodev.spring.data.fixture.Note;
import cn.dinodev.spring.data.fixture.Repositories.GenericNoteRepository;
import cn.dinodev.spring.data.fixture.Repositories.NoteDto;
import cn.dinodev.spring.data.fixture.Repositories.NoteQueryRepository;
import cn.dinodev.spring.data.fixture.Repositories.NoteTitle;
import cn.dinodev.spring.data.fixture.TestDataConfig;
import cn.dinodev.spring.data.repository.support.RepositoryContext;
import cn.dinodev.spring.data.repository.support.RepositoryProxies;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.spring.data.scope.MissingTenantException;

@SpringJUnitConfig(TestDataConfig.class)
@DisplayName("派生查询")
class DerivedQueryTest {

  @Autowired
  private NoteQueryRepository notes;

  @Autowired
  private JdbcTemplate jdbc;

  @Autowired
  private RepositoryContext ctx;

  private static Note note(final String title, final Note.Level level, final Integer order) {
    final Note note = new Note(title);
    note.setLevel(level);
    note.setOrder(order);
    note.setTags(List.of(title + "-tag"));
    return note;
  }

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM t_note");
    DataScope.runAsTenant("ta", () -> {
      notes.insert(note("alpha", Note.Level.HIGH, 1));
      notes.insert(note("beta", Note.Level.LOW, 2));
      notes.insert(note("gamma", Note.Level.HIGH, 3));
      notes.insert(note("50%_off", Note.Level.LOW, 4));
    });
    DataScope.runAsTenant("tb", () -> notes.insert(note("alpha", Note.Level.HIGH, 9)));
  }

  @Nested
  @DisplayName("条件、排序与限制")
  class Conditions {

    @Test
    @DisplayName("等值、And / Or、比较、In、Between、IsNull")
    void predicates() {
      DataScope.runAsTenant("ta", () -> {
        assertEquals(1, notes.findAllByTitle("alpha").size(), "tenant scope applies");
        assertEquals(List.of("alpha", "gamma"), titles(notes.findByTitleIn(List.of("alpha", "gamma", "zzz"))));
        assertTrue(notes.findByTitleIn(List.of()).isEmpty());
        assertEquals(List.of("gamma"), titles(notes.findByLevelAndOrderGreaterThan(Note.Level.HIGH, 1)));
        assertEquals(List.of("50%_off", "beta", "gamma"),
            titles(notes.findByTitleOrLevelOrderByTitleAsc("gamma", Note.Level.LOW)));
        assertEquals(2, notes.findByOrderBetween(2, 3).size());
        assertEquals(4, notes.findByGradeIsNullOrderByTitleAsc().size());
      });
    }

    @Test
    @DisplayName("LIKE 系列：Containing / StartingWith 自动转义，Like 使用调用方模式，空值抛异常")
    void like() {
      DataScope.runAsTenant("ta", () -> {
        assertEquals(List.of("50%_off"), titles(notes.findByTitleContainingOrderByTitleAsc("%_")));
        assertEquals(List.of("alpha", "gamma"), titles(notes.findByTitleContainingOrderByTitleAsc("a").stream()
            .filter(n -> !n.getTitle().startsWith("b") && !n.getTitle().startsWith("5")).toList()));
        assertEquals(List.of("beta"), titles(notes.findByTitleStartingWith("be")));
        assertEquals(List.of("alpha", "beta", "gamma"), titles(notes.findByTitleLike("%a")).stream().sorted()
            .toList());
        assertThrows(IllegalArgumentException.class, () -> notes.findByTitleContainingOrderByTitleAsc(""));
        assertThrows(IllegalArgumentException.class, () -> notes.findByTitleLike(null));
      });
    }

    @Test
    @DisplayName("First / Top、单值、Optional、单值多结果报错")
    void singleAndLimit() {
      DataScope.runAsTenant("ta", () -> {
        notes.insert(note("alpha", Note.Level.LOW, 5));
        final Note latest = notes.findFirstByTitleOrderByIdDesc("alpha").orElseThrow();
        assertEquals(5, latest.getOrder());
        assertTrue(notes.findFirstByTitleOrderByIdDesc("none").isEmpty());
        assertEquals("beta", notes.getByTitle("beta").getTitle());
        assertNull(notes.getByTitle("none"));
        assertThrows(IncorrectResultSizeDataAccessException.class, () -> notes.getByTitle("alpha"));
        assertEquals(List.of("gamma", "beta"), titles(notes.findTop2ByOrderByTitleDesc()));
      });
    }

    @Test
    @DisplayName("Topics 不是 Top 关键字；Or 分支中的空 NotIn 恒为真；泛型基础仓库")
    void reviewRegressions() {
      DataScope.runAsTenant("ta", () -> {
        assertEquals(2, notes.findTopicsByLevel(Note.Level.HIGH).size());
        assertEquals(4, notes.findByTitleOrLevelNotIn("alpha", List.of()).size());
        assertEquals(List.of("alpha"), titles(notes.findByTitleOrLevelNotIn("alpha", List.of(Note.Level.HIGH,
            Note.Level.LOW))));
        final GenericNoteRepository generic = RepositoryProxies.create(GenericNoteRepository.class, ctx);
        assertEquals(List.of("beta"), titles(generic.findByTitleStartingWith("be")));
        assertEquals("gamma", generic.findFirstByTitle("gamma").orElseThrow().getTitle());
      });
    }

    @Test
    @DisplayName("count / exists / delete（逻辑删除）")
    void countExistsDelete() {
      DataScope.runAsTenant("ta", () -> {
        assertEquals(2L, notes.countByLevel(Note.Level.HIGH));
        assertTrue(notes.existsByTitle("beta"));
        assertEquals(1, notes.deleteByTitle("beta"));
        assertFalse(notes.existsByTitle("beta"));
        assertTrue(notes.withDeleted().findById(
            jdbc.queryForObject("SELECT id FROM t_note WHERE title = 'beta'", Long.class)).isPresent());
      });
      assertEquals(1L, DataScope.runAsTenant("tb", () -> notes.countByLevel(Note.Level.HIGH)));
      assertThrows(MissingTenantException.class, () -> notes.countByLevel(Note.Level.HIGH));
    }

    @Test
    @DisplayName("分页与 Sort 参数")
    void pageAndSort() {
      DataScope.runAsTenant("ta", () -> {
        final Page<Note> page = notes.findByLevel(Note.Level.HIGH, PageRequest.of(0, 1, Sort.desc("title")));
        assertEquals(2, page.getTotalElements());
        assertEquals(List.of("gamma"), titles(page.getContent()));
        assertEquals(List.of("50%_off", "beta"), titles(notes.findByLevel(Note.Level.LOW, Sort.asc("title"))));
        assertThrows(IllegalArgumentException.class, () -> notes.findByLevel(Note.Level.LOW, Sort.asc("nope")));
      });
    }
  }

  @Nested
  @DisplayName("按返回类型投影")
  class Projections {

    @Test
    @DisplayName("接口投影只取 getter 列（含 JSON 列），DTO 只取能映射的属性，动态投影")
    void projections() {
      DataScope.runAsTenant("ta", () -> {
        final List<NoteTitle> titles = notes.findByOrderGreaterThanEqualOrderByOrderAsc(3);
        assertEquals(2, titles.size());
        assertEquals("gamma", titles.get(0).getTitle());
        assertEquals(Note.Level.HIGH, titles.get(0).getLevel());
        assertEquals(List.of("gamma-tag"), titles.get(0).getTags());

        final List<NoteDto> dtos = notes.findDtoByLevel(Note.Level.LOW);
        assertEquals(2, dtos.size());
        assertEquals(List.of(dtos.get(0).getTitle() + "-tag"), dtos.get(0).getTags());
        assertNull(dtos.get(0).getNotAColumn());

        assertEquals("alpha", notes.findByTitle("alpha", NoteTitle.class).get(0).getTitle());
        assertEquals("alpha", notes.findByTitle("alpha", NoteDto.class).get(0).getTitle());
        assertEquals(1, notes.findByTitle("alpha", Note.class).get(0).getOrder());
      });
    }

    @Test
    @DisplayName("生成的 SQL 只包含投影需要的列")
    void selectedColumns() {
      final List<String> sqls = new java.util.ArrayList<>();
      final var recording = new JdbcTemplate(jdbc.getDataSource()) {
        @Override
        public <T> List<T> query(final String sql, final org.springframework.jdbc.core.RowMapper<T> mapper,
            final Object... args) {
          sqls.add(sql);
          return super.query(sql, mapper, args);
        }
      };
      final var recordingCtx = new RepositoryContext(recording, ctx.dialect(), ctx.codec(), ctx.tenantNaming());
      final NoteQueryRepository repo = RepositoryProxies.create(NoteQueryRepository.class, recordingCtx);
      DataScope.runAsTenant("ta", () -> {
        repo.findByOrderGreaterThanEqualOrderByOrderAsc(3);
        repo.findDtoByLevel(Note.Level.LOW);
        repo.findByTitle("alpha", NoteTitle.class);
        repo.findAllByTitle("alpha");
      });
      assertTrue(sqls.get(0).startsWith("SELECT \"title\", \"level\", \"tags\" FROM")
          || sqls.get(0).matches("SELECT (\"(title|level|tags)\"(, )?){3} FROM.*"), sqls.get(0));
      assertTrue(sqls.get(1).matches("SELECT (\"(title|tags)\"(, )?){2} FROM.*"), sqls.get(1));
      assertTrue(sqls.get(2).matches("SELECT (\"(title|level|tags)\"(, )?){3} FROM.*"), sqls.get(2));
      assertTrue(sqls.get(3).startsWith("SELECT * FROM"), sqls.get(3));
    }
  }

  /** 测试用的 @Query 注解。 */
  @Retention(RetentionPolicy.RUNTIME)
  @interface Query {
    String value();
  }

  interface UnknownProperty extends DinoRepository<Account, String> {
    List<Account> findByName(String name);
  }

  interface WrongArity extends DinoRepository<Account, String> {
    List<Account> findByBalanceBetween(Long from);
  }

  interface WithQuery extends DinoRepository<Account, String> {
    @Query("select * from t_account")
    List<Account> findByBalance(Long balance);
  }

  interface PageWithoutRequest extends DinoRepository<Account, String> {
    Page<Account> findByBalance(Long balance);
  }

  interface BadCount extends DinoRepository<Account, String> {
    String countByBalance(Long balance);
  }

  interface BadProjection extends DinoRepository<Account, String> {
    /** 投影。 */
    interface Wrong {
      String getNickname();
    }

    List<Wrong> findByBalance(Long balance);
  }

  interface BadVerb extends DinoRepository<Account, String> {
    List<Account> loadByBalance(Long balance);
  }

  @Test
  @DisplayName("不合法的方法在创建代理时报错")
  void invalidMethods() {
    for (Class<?> type : List.of(UnknownProperty.class, WrongArity.class, WithQuery.class, PageWithoutRequest.class,
        BadCount.class, BadProjection.class, BadVerb.class)) {
      @SuppressWarnings({ "unchecked", "rawtypes" })
      final IllegalStateException error = assertThrows(IllegalStateException.class,
          () -> RepositoryProxies.create((Class) type, ctx), type.getSimpleName());
      assertTrue(error.getMessage().contains(type.getSimpleName()), error.getMessage());
    }
  }

  private static List<String> titles(final List<Note> list) {
    return list.stream().map(Note::getTitle).toList();
  }
}
