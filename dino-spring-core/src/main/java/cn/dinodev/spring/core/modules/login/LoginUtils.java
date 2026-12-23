// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.login;

import java.io.Serializable;

import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.sys.UserType;
import cn.dinodev.spring.commons.utils.Assert;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.PasswordHashes;
import cn.dinodev.spring.core.sys.user.UserService;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

/**
 * 登录相关的工具方法
 *
 * @author Cody Lu
 */
@Slf4j
@UtilityClass
public final class LoginUtils {

  /**
   * 登录所在的租户，取自请求路径。隶属租户的用户（{@link UserType#isTenantUser()}）必须有租户，
   * 且用户自身的租户非空时必须与之一致。
   *
   * @param user 登录用户
   * @return 租户，平台用户或不分租户的应用可能为 null
   */
  public static Tenant loginTenant(User<?> user) {
    var tenant = ContextHelper.currentTenant();
    var userType = user.getUserType();
    if (userType != null && userType.isTenantUser()) {
      Assert.notNull(tenant, Status.CODE.FAIL_TENANT_NOT_EXIST);
      Assert.isTrue(StringUtils.isBlank(user.getTenantId()) || user.getTenantId().equals(tenant.getId()),
          Status.CODE.FAIL_LOGIN_DENNY);
    }
    return tenant;
  }

  /**
   * 租户ID，没有租户时为 null。
   *
   * @param tenant 租户
   * @return 租户ID
   */
  public static String tenantId(Tenant tenant) {
    return tenant == null ? null : tenant.getId();
  }

  /**
   * 为用户生成登录令牌，填充登录认证信息，并触发登录回调；租户按 {@link #loginTenant(User)} 校验，
   * 不使用应用在登录控制器或服务中覆盖的规则
   *
   * @param <U> 用户类型
   * @param <K> 用户ID类型
   * @param user 登录用户
   * @param plt 登录平台
   * @param guid 设备标识
   * @param auth 待填充的登录认证信息
   * @param tokenService 令牌服务
   * @param userService 用户服务
   * @return 填充后的登录认证信息
   */
  public static <U extends User<K>, K extends Serializable> LoginAuth<U, K> loginAuth(U user, String plt, String guid,
      LoginAuth<U, K> auth, TokenService tokenService, UserService<U, K> userService) {
    auth.setUser(user);
    var tenant = loginTenant(user);
    auth.setCurrentTenant(tenant);

    String userType = user.getUserType() != null ? user.getUserType().getType() : "";
    var princ = TokenPrincaple.builder()//
        .tenantId(StringUtils.defaultString(tenantId(tenant)))//
        .userId(String.valueOf(user.getId()))//
        .userType(userType)//
        .guid(String.valueOf(guid))//
        .plt(String.valueOf(plt))//
        .build();

    auth.setAuthToken(tokenService.genLoginToken(princ, user.getSecretKey()));
    userService.onLogin(user.getUserType(), String.valueOf(user.getId()));
    return auth;
  }

  /**
   * 验证用户密码（兼容历史格式），验证通过且仍是历史格式时触发 {@link UserService#upgradePasswordHash}
   *
   * @param <U> 用户类型
   * @param <K> 用户ID类型
   * @param user 用户
   * @param password 密码
   * @param userService 用户服务
   * @return 是否验证通过
   */
  public static <U extends User<K>, K extends Serializable> boolean verifyUserPassword(U user, String password,
      UserService<U, K> userService) {
    if (!PasswordHashes.verify(user, password)) {
      return false;
    }
    if (PasswordHashes.needsUpgrade(user.getPasswordHash())) {
      try {
        userService.upgradePasswordHash(user.getUserType(), String.valueOf(user.getId()),
            () -> PasswordHashes.encode(password));
      } catch (RuntimeException e) {
        // 升级失败不影响本次登录，下次登录会再次尝试
        log.warn("upgrade password hash failed, user={}", user.getId(), e);
      }
    }
    return true;
  }
}
