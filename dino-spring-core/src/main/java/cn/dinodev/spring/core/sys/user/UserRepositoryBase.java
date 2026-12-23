// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.user;

import java.io.Serializable;
import java.util.Optional;

import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import cn.dinodev.sql.builder.WhereClause;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author Cody Lu
 */

@NoRepositoryBean
public interface UserRepositoryBase<T extends UserEntityBase<K>, K extends Serializable>
    extends DinoRepository<T, K> {

  /** 租户列。 */
  String COLUMN_TENANT_ID = "tenant_id";

  /**
   * 按手机号与用户类型查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param mobile 手机号
   * @param userType 用户类型
   * @return 用户
   */
  default Optional<T> findUserByMobile(String tenantId, String mobile, UserType userType) {
    return inTenant(tenantId, () -> findFirst(
        ofTenant(select(), tenantId).eq(column("mobile"), mobile).eq(column("user_type"), userType)));
  }

  /**
   * 按手机号查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param mobile 手机号
   * @return 用户
   */
  default Optional<T> findUserByMobile(String tenantId, String mobile) {
    return inTenant(tenantId, () -> findFirst(
        ofTenant(select(), tenantId).eq(column("mobile"), mobile)));
  }

  /**
   * 按登录名与用户类型查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param username 登录名
   * @param userType 用户类型
   * @return 用户
   */
  default Optional<T> findUserByLoginName(String tenantId, String username, UserType userType) {
    return inTenant(tenantId, () -> findFirst(
        ofTenant(select(), tenantId).eq(column("login_name"), username).eq(column("user_type"), userType)));
  }

  /**
   * 按登录名查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param username 登录名
   * @return 用户
   */
  default Optional<T> findUserByLoginName(String tenantId, String username) {
    return inTenant(tenantId, () -> findFirst(
        ofTenant(select(), tenantId).eq(column("login_name"), username)));
  }

  /**
   * 更新最后登录时间
   *
   * @param tenantId 租户ID
   * @param id 用户ID
   */
  @Transactional(rollbackFor = Exception.class)
  default void updateLastLogin(String tenantId, K id) {
    inTenant(tenantId, () -> execute(
        ofTenant(update().setNow(column("last_login_at")), tenantId).eq(column("id"), id)));
  }

  /** 用户不按租户隔离、但表中有租户列时，按该列过滤；按租户隔离时由作用域过滤。 */
  private <W extends WhereClause<W>> W ofTenant(W sql, String tenantId) {
    if (entityMeta().isTenantable() || entityMeta().findColumn(COLUMN_TENANT_ID).isEmpty()) {
      return sql;
    }
    return sql.eq(column(COLUMN_TENANT_ID), tenantId);
  }
}
