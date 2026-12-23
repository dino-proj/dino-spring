// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.user;

import java.io.Serializable;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Supplier;

import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.sys.UserType;

/**
 *
 * @author Cody Lu
 */

public interface UserService<T extends User<K>, K extends Serializable> {

  /**
   * 根据用户类型和用户ID获取用户信息
   * @param userType 用户类型
   * @param userId 用户ID
   * @return
   */
  Optional<T> getUserById(UserType userType, String userId);

  /**
   * 用户是否是超级用户
   * @param userType 用户类型
   * @param userId 用户ID
   * @return
   */
  boolean isSuperAdmin(UserType userType, String userId);

  /**
   * 获取用户所有角色
   * @param userType 用户类型
   * @param userId 用户ID
   * @return
   */
  Collection<String> getRoles(UserType userType, String userId);

  /**
   * 获取用户所有权限
   * @param userType 用户类型
   * @param userId 用户ID
   * @return
   */
  Collection<String> getPermissions(UserType userType, String userId);

  /**
   * 用户登录后的回调
   * @param userType 用户类型
   * @param userId 用户ID
   */
  void onLogin(UserType userType, String userId);

  /**
   * 密码以历史格式校验通过后的升级回调，默认不升级。
   *
   * <p>覆盖后把 {@code newHash.get()}（计算较慢，仅在需要时调用）存入该用户的 password_hash 即可。
   * 旧版本的节点不能识别新格式，应在所有节点都升级后再覆盖此方法。
   *
   * @param userType 用户类型
   * @param userId 用户ID
   * @param newHash 当前格式的密码哈希，见 {@link PasswordHashes#encode}
   */
  default void upgradePasswordHash(UserType userType, String userId, Supplier<String> newHash) {
    // 默认保留历史格式
  }

}
