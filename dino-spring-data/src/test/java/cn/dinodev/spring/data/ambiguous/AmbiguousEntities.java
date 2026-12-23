// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.ambiguous;

import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import jakarta.persistence.Table;

/**
 * 同一实体基类有两个实体，无法确定仓库使用哪一个。
 */
public final class AmbiguousEntities {

  private AmbiguousEntities() {
  }

  /** 基类。 */
  public abstract static class Base extends EntityBase<Long> {
    private static final long serialVersionUID = 1L;
  }

  /** 实体一。 */
  @Table(name = "t_one")
  public static class One extends Base {
    private static final long serialVersionUID = 1L;
  }

  /** 实体二。 */
  @Table(name = "t_two")
  public static class Two extends Base {
    private static final long serialVersionUID = 1L;
  }

  /** 以基类声明的仓库。 */
  public interface BaseRepository extends DinoRepository<Base, Long> {
  }
}
