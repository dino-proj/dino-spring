// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import cn.dinodev.spring.commons.page.Sort;

import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;

/**
 * 测试仓库。
 */
public final class Repositories {

  private Repositories() {
  }

  /**
   * Note 仓库，含自定义 default 方法。
   */
  public interface NoteRepository extends DinoRepository<Note, Long> {

    /**
     * @param title 标题
     * @return 结果
     */
    default List<Note> findByTitle(final String title) {
      return list(select().eq(column("title"), title));
    }

    /**
     * 普通条件中的 OR 不能绕过租户 / 逻辑删除作用域。
     *
     * @param first 标题一
     * @param second 标题二
     * @return 结果
     */
    default List<Note> findEither(final String first, final String second) {
      return list(select().anyOf(g -> g.eq(column("title"), first).eq(column("title"), second)));
    }
  }

  /**
   * 接口投影（闭合）。
   */
  public interface NoteTitle {

    /**
     * @return 标题
     */
    String getTitle();

    /**
     * @return 级别
     */
    Note.Level getLevel();

    /**
     * @return 标签（JSON 列）
     */
    List<String> getTags();
  }

  /**
   * DTO 投影：只有能映射到实体属性的字段被查询。
   */
  @lombok.Data
  public static class NoteDto {
    private String title;
    private List<String> tags;
    private String notAColumn;
  }

  /**
   * 派生查询仓库。
   */
  public interface NoteQueryRepository extends DinoRepository<Note, Long> {

    /** @param title 标题 @return 结果 */
    List<Note> findAllByTitle(String title);

    /** @param title 标题 @return 结果 */
    Optional<Note> findFirstByTitleOrderByIdDesc(String title);

    /** @param title 标题 @return 结果 */
    Note getByTitle(String title);

    /** @param titles 标题 @return 结果 */
    List<Note> findByTitleIn(Collection<String> titles);

    /** @param level 级别 @param order 序号 @return 结果 */
    List<Note> findByLevelAndOrderGreaterThan(Note.Level level, int order);

    /** @param title 标题 @param level 级别 @return 结果 */
    List<Note> findByTitleOrLevelOrderByTitleAsc(String title, Note.Level level);

    /** @param keyword 关键字 @return 结果 */
    List<Note> findByTitleContainingOrderByTitleAsc(String keyword);

    /** @param prefix 前缀 @return 结果 */
    List<Note> findByTitleStartingWith(String prefix);

    /** @param pattern 模式 @return 结果 */
    List<Note> findByTitleLike(String pattern);

    /** @return 结果 */
    List<Note> findByGradeIsNullOrderByTitleAsc();

    /** @param from 起 @param to 止 @return 结果 */
    List<Note> findByOrderBetween(int from, int to);

    /** @param level 级别 @return 条数 */
    long countByLevel(Note.Level level);

    /** @param title 标题 @return 是否存在 */
    boolean existsByTitle(String title);

    /** @param title 标题 @return 删除条数 */
    int deleteByTitle(String title);

    /** @param level 级别 @param page 分页 @return 分页 */
    Page<Note> findByLevel(Note.Level level, PageRequest page);

    /** @param level 级别 @param sort 排序 @return 结果 */
    List<Note> findByLevel(Note.Level level, Sort sort);

    /** @return 结果 */
    List<Note> findTop2ByOrderByTitleDesc();

    /** @param order 序号 @return 投影 */
    List<NoteTitle> findByOrderGreaterThanEqualOrderByOrderAsc(int order);

    /** @param level 级别 @return DTO */
    List<NoteDto> findDtoByLevel(Note.Level level);

    /**
     * @param <R> 结果类型
     * @param title 标题
     * @param type 结果类型
     * @return 动态投影
     */
    <R> List<R> findByTitle(String title, Class<R> type);

    /** @param level 级别 @return 结果（Topics 不是 Top 关键字） */
    List<Note> findTopicsByLevel(Note.Level level);

    /** @param title 标题 @param levels 排除的级别 @return 结果 */
    List<Note> findByTitleOrLevelNotIn(String title, Collection<Note.Level> levels);
  }

  /**
   * 带泛型的基础仓库：派生查询的返回类型由具体子接口决定。
   *
   * @param <E> 实体类型
   */
  @NoRepositoryBean
  public interface TitledRepository<E extends Note> extends DinoRepository<E, Long> {

    /** @param prefix 前缀 @return 结果 */
    List<E> findByTitleStartingWith(String prefix);

    /** @param title 标题 @return 结果 */
    Optional<E> findFirstByTitle(String title);
  }

  /**
   * 泛型基础仓库的具体子接口（测试中手动创建代理）。
   */
  @NoRepositoryBean
  public interface GenericNoteRepository extends TitledRepository<Note> {
  }

  /**
   * Account 仓库。
   */
  public interface AccountRepository extends DinoRepository<Account, String> {
  }

  /**
   * Ledger 仓库。
   */
  public interface LedgerRepository extends DinoRepository<Ledger, Long> {
  }

  /**
   * Profile 仓库。
   */
  public interface ProfileRepository extends DinoRepository<Profile, Long> {
  }

  /**
   * 遗留风格的抽象方法，创建代理时应失败（不参与扫描）。
   */
  @NoRepositoryBean
  public interface BadRepository extends DinoRepository<Account, String> {

    /**
     * @param name 名称
     * @return 结果
     */
    List<Account> findByName(String name);
  }
}
