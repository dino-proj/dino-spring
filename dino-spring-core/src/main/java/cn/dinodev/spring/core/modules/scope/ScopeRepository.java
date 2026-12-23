// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.scope;

import java.util.Optional;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 * @date 2022-03-30 17:14:41
 */

public interface ScopeRepository extends DinoRepository<ScopeEntityBase, Long> {

  /**
   * 按规则 hash 查询当前租户下的 scope id
   *
   * @param hash 规则 hash
   * @return id
   */
  default Optional<Long> getByRuleHash(String hash) {
    return queryFirst(select().column(column("id")).eq(column("rule_hash"), hash), Long.class);
  }
}
