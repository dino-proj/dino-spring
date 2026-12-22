// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.user;

import java.io.Serializable;
import java.util.Optional;

import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import cn.dinodev.spring.data.scope.DataScope;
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
    return DataScope.runAsTenant(tenantId, () -> findFirst(select().eq(column("mobile"), mobile)
        .eq(COLUMN_TENANT_ID, tenantId).eq(column("user_type"), userType)));
  }

  /**
   * 按手机号查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param mobile 手机号
   * @return 用户
   */
  default Optional<T> findUserByMobile(String tenantId, String mobile) {
    return DataScope.runAsTenant(tenantId,
        () -> findFirst(select().eq(column("mobile"), mobile).eq(COLUMN_TENANT_ID, tenantId)));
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
    return DataScope.runAsTenant(tenantId, () -> findFirst(select().eq(column("login_name"), username)
        .eq(COLUMN_TENANT_ID, tenantId).eq(column("user_type"), userType)));
  }

  /**
   * 按登录名查询指定租户的用户
   *
   * @param tenantId 租户ID
   * @param username 登录名
   * @return 用户
   */
  default Optional<T> findUserByLoginName(String tenantId, String username) {
    return DataScope.runAsTenant(tenantId,
        () -> findFirst(select().eq(column("login_name"), username).eq(COLUMN_TENANT_ID, tenantId)));
  }

  /**
   * 更新最后登录时间
   *
   * @param tenantId 租户ID
   * @param id 用户ID
   */
  @Transactional(rollbackFor = Exception.class)
  default void updateLastLogin(String tenantId, K id) {
    DataScope.runAsTenant(tenantId, () -> execute(update().setNow(column("last_login_at"))
        .eq(column("id"), id).eq(COLUMN_TENANT_ID, tenantId)));
  }
}
