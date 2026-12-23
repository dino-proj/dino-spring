// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.user;

import java.io.Serializable;
import java.util.Optional;

import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import cn.dinodev.spring.data.scope.DataScope;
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
   * 按手机号与用户类型查询用户
   *
   * @param mobile 手机号
   * @param userType 用户类型
   * @return 用户
   */
  default Optional<T> findUserByMobile(String mobile, UserType userType) {
    return findFirst(ofTenant(select()).eq(column("mobile"), mobile).eq(column("user_type"), userType));
  }

  /**
   * 按手机号查询用户
   *
   * @param mobile 手机号
   * @return 用户
   */
  default Optional<T> findUserByMobile(String mobile) {
    return findFirst(ofTenant(select()).eq(column("mobile"), mobile));
  }

  /**
   * 按登录名与用户类型查询用户
   *
   * @param username 登录名
   * @param userType 用户类型
   * @return 用户
   */
  default Optional<T> findUserByLoginName(String username, UserType userType) {
    return findFirst(
        ofTenant(select()).eq(column("login_name"), username).eq(column("user_type"), userType));
  }

  /**
   * 按登录名查询用户
   *
   * @param username 登录名
   * @return 用户
   */
  default Optional<T> findUserByLoginName(String username) {
    return findFirst(ofTenant(select()).eq(column("login_name"), username));
  }

  /**
   * 更新最后登录时间
   *
   * @param id 用户ID
   */
  @Transactional(rollbackFor = Exception.class)
  default void updateLastLogin(K id) {
    execute(ofTenant(update().setNow(column("last_login_at"))).eq(column("id"), id));
  }

  /** 按租户隔离时由作用域过滤；实体没有声明隔离、但表中有租户列时，仍只查当前租户（没有租户时只查平台用户）。 */
  private <W extends WhereClause<W>> W ofTenant(W sql) {
    if (DataScope.isSystem() || entityMeta().isTenantable()
        || entityMeta().findColumn(COLUMN_TENANT_ID).isEmpty()) {
      return sql;
    }
    return sql.eqOrIsNull(column(COLUMN_TENANT_ID), DataScope.currentTenantId().orElse(null));
  }
}
