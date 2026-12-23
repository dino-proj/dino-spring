// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import java.util.List;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import cn.dinodev.spring.data.scope.DataScope;

import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 * @date 2022-05-06 08:30:43
 */

public interface UserRoleRepository extends DinoRepository<UserRoleEntity, Long> {

  /** 租户列。 */
  String COLUMN_TENANT_ID = "tenant_id";
  /** 用户类型列。 */
  String COLUMN_USER_TYPE = "user_type";
  /** 用户ID列。 */
  String COLUMN_USER_ID = "user_id";
  /** 角色ID列。 */
  String COLUMN_ROLE_ID = "role_id";

  /**
   * 为用户添加角色（已存在的忽略）
   *
   * @param tenantId 租户ID
   * @param userType 用户类型
   * @param userId 用户ID
   * @param roleIds 角色ID
   * @return 角色数量
   */
  @Transactional(rollbackFor = Exception.class)
  default Optional<Integer> addUserRoles(String tenantId, String userType, String userId, List<Long> roleIds) {
    return DataScope.runAsTenant(tenantId, () -> {
      var sql = select().columns("id", COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId)
          .in(COLUMN_ROLE_ID, roleIds);
      var existRoles = this.queryForMap(sql, COLUMN_ROLE_ID, Long.class, "id", Long.class);
      roleIds.stream().filter(roleId -> !existRoles.containsKey(roleId))
          .map(roleId -> UserRoleEntity.builder()
              .userType(userType)
              .userId(userId)
              .roleId(roleId)
              .status(Code.STATUS.OK.getName())
              .build())
          .forEach(this::insert);
      return Optional.of(roleIds.size());
    });
  }

  /**
   * 移除用户角色；roleIds 为空时移除该用户的全部角色
   *
   * @param tenantId 租户ID
   * @param userType 用户类型
   * @param userId 用户ID
   * @param roleIds 角色ID
   * @return 删除数量
   */
  @Transactional(rollbackFor = Exception.class)
  default Optional<Integer> removeUserRoles(String tenantId, String userType, String userId, List<Long> roleIds) {
    // roleIds 为空时不删除任何角色，删除全部请用 removeAllUserRoles
    if (roleIds == null || roleIds.isEmpty()) {
      return Optional.of(0);
    }
    return DataScope.runAsTenant(tenantId, () -> Optional.of(this.deleteWhere(w -> w.eq(COLUMN_USER_TYPE, userType)
        .eq(COLUMN_USER_ID, userId).in(COLUMN_ROLE_ID, roleIds))));
  }

  /**
   * 删除用户的全部角色
   *
   * @param tenantId 租户 ID
   * @param userType 用户类型
   * @param userId 用户 ID
   * @return 删除的数量
   */
  @Transactional(rollbackFor = Exception.class)
  default int removeAllUserRoles(String tenantId, String userType, String userId) {
    return DataScope.runAsTenant(tenantId,
        () -> this.deleteWhere(w -> w.eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId)));
  }

  /**
   * 查询用户的角色ID；tenantId 为空时查询该用户在所有租户下的角色（系统作用域）
   *
   * @param tenantId 租户ID，可为空
   * @param userType 用户类型
   * @param userId 用户ID
   * @return 角色ID
   */
  default List<Long> getUserRoles(String tenantId, String userType, String userId) {
    if (StringUtils.isBlank(tenantId)) {
      return DataScope.runAsSystem("query user roles across tenants",
          () -> queryList(select().column(COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId),
              Long.class));
    }
    return DataScope.runAsTenant(tenantId, () -> queryList(
        select().column(COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId), Long.class));
  }

  /**
   * 分页查询用户的角色ID
   *
   * @param tenantId 租户ID
   * @param userType 用户类型
   * @param userId 用户ID
   * @param pageable 分页
   * @return 角色ID
   */
  default Page<Long> listUserRoles(String tenantId, String userType, String userId, PageRequest pageable) {
    return DataScope.runAsTenant(tenantId, () -> this.page(
        select().column(COLUMN_ROLE_ID).eq(COLUMN_USER_TYPE, userType).eq(COLUMN_USER_ID, userId), pageable,
        Long.class));
  }

}
