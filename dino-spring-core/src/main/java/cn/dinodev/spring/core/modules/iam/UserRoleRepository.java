// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import java.util.List;
import java.util.Optional;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import org.springframework.transaction.annotation.Transactional;


import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 * @date 2022-05-06 08:30:43
 */

public interface UserRoleRepository extends DinoRepository<UserRoleEntityBase, Long> {

  /** 用户类型列。 */
  String COLUMN_USER_TYPE = "user_type";
  /** 用户ID列。 */
  String COLUMN_USER_ID = "user_id";
  /** 角色ID列。 */
  String COLUMN_ROLE_ID = "role_id";

  /**
   * 为用户添加角色（已存在的忽略）
   *
   * @param userType 用户类型
   * @param userId 用户ID
   * @param roleIds 角色ID
   * @return 角色数量
   */
  @Transactional(rollbackFor = Exception.class)
  default Optional<Integer> addUserRoles(String userType, String userId, List<Long> roleIds) {
    requireTenant();
    var sql = select().columns("id", COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId)
        .in(COLUMN_ROLE_ID, roleIds);
    var existRoles = this.queryForMap(sql, COLUMN_ROLE_ID, Long.class, "id", Long.class);
    roleIds.stream().filter(roleId -> !existRoles.containsKey(roleId))
        .map(roleId -> {
          var userRole = newEntity();
          userRole.setUserType(userType);
          userRole.setUserId(userId);
          userRole.setRoleId(roleId);
          userRole.setStatus(Code.STATUS.OK.getName());
          return userRole;
        })
        .forEach(this::insert);
    return Optional.of(roleIds.size());
  }

  /**
   * 移除用户角色；roleIds 为空时不移除，移除全部用 {@link #removeAllUserRoles}
   *
   * @param userType 用户类型
   * @param userId 用户ID
   * @param roleIds 角色ID
   * @return 删除数量
   */
  @Transactional(rollbackFor = Exception.class)
  default Optional<Integer> removeUserRoles(String userType, String userId, List<Long> roleIds) {
    if (roleIds == null || roleIds.isEmpty()) {
      return Optional.of(0);
    }
    return Optional.of(this.deleteWhere(w -> w.eq(COLUMN_USER_TYPE, userType)
        .eq(COLUMN_USER_ID, userId).in(COLUMN_ROLE_ID, roleIds)));
  }

  /**
   * 删除用户的全部角色
   *
   * @param userType 用户类型
   * @param userId 用户 ID
   * @return 删除的数量
   */
  @Transactional(rollbackFor = Exception.class)
  default int removeAllUserRoles(String userType, String userId) {
    return this.deleteWhere(w -> w.eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId));
  }

  /**
   * 查询用户的角色ID；跨租户查询时在 {@link cn.dinodev.spring.data.scope.DataScope#runAsSystem} 中调用
   *
   * @param userType 用户类型
   * @param userId 用户ID
   * @return 角色ID
   */
  default List<Long> getUserRoles(String userType, String userId) {
    return queryList(
        select().column(COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId), Long.class);
  }

  /**
   * 分页查询用户的角色ID
   *
   * @param userType 用户类型
   * @param userId 用户ID
   * @param pageable 分页
   * @return 角色ID
   */
  default Page<Long> listUserRoles(String userType, String userId, PageRequest pageable) {
    return this.page(
        select().column(COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId), pageable,
        Long.class);
  }

}
