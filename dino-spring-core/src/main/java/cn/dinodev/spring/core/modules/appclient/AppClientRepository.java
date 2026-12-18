// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.appclient;

import java.util.List;

import cn.dinodev.spring.core.sys.tenant.TenantEntity;
import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * @author Cody Lu
 */

public interface AppClientRepository extends DinoRepository<AppClientEntity, String> {

  /**
   * 查询应用绑定的租户
   *
   * @param appClientId 应用ID
   * @return 租户列表
   */
  default List<TenantEntity> findBindTenants(String appClientId) {
    var sql = selectFrom(TenantEntity.class, "t");
    sql.column("t.*");
    sql.innerJoin("sys_app_client_tenant_rel", "r", "t.id", "r.tenant_id");
    sql.eq("r.app_client_id", appClientId);
    return this.queryList(sql, TenantEntity.class);
  }
}
