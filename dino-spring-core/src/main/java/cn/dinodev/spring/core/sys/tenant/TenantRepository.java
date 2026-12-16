// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.tenant;

import java.util.Optional;

import jakarta.annotation.Nonnull;

import cn.dinodev.spring.data.dao.CrudRepositoryBase;
import org.springframework.data.jdbc.repository.query.Query;

/**
 *
 * @author Cody Lu
 */

public interface TenantRepository extends CrudRepositoryBase<TenantEntity, String> {

  /**
   * 通过域值获取租户信息
   * @param domain
   * @return
   */
  @Query("SELECT * FROM sys_tenant WHERE custom_domain = :domain")
  Optional<TenantEntity> getByDomain(@Nonnull String domain);

  /**
   * 通过code获取租户信息
   * @param code
   * @return
   */
  @Query("SELECT * FROM sys_tenant WHERE code = :code")
  Optional<TenantEntity> getByCode(@Nonnull String code);
}
