// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.tenant;

import java.util.Optional;

import jakarta.annotation.Nonnull;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 */

public interface TenantRepository extends DinoRepository<TenantEntity, String> {

  /**
   * 按自定义域名查询租户
   *
   * @param domain 域名
   * @return 租户
   */
  default Optional<TenantEntity> getByDomain(@Nonnull String domain) {
    return findFirst(select().eq(column("custom_domain"), domain));
  }

  /**
   * 按租户编码查询租户
   *
   * @param code 编码
   * @return 租户
   */
  default Optional<TenantEntity> getByCode(@Nonnull String code) {
    return findFirst(select().eq(column("code"), code));
  }
}
