// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.split.repository;

import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * 只有实体基类与仓库的包。
 */
public final class SplitRepositories {

  private SplitRepositories() {
  }

  /** 实体基类。 */
  public abstract static class SplitBase extends EntityBase<Long> {
    private static final long serialVersionUID = 1L;
  }

  /** 以基类声明的仓库。 */
  public interface SplitRepository extends DinoRepository<SplitBase, Long> {
  }
}
