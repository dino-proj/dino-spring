package cn.dinodev.spring.core.modules.login;

import java.io.Serializable;

import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.UserService;
import lombok.experimental.UtilityClass;

@UtilityClass
public final class LoginUtils {

  public static <U extends User<K>, K extends Serializable> LoginAuth<U, K> loginAuth(U user, String plt, String guid,
      LoginAuth<U, K> auth, TokenService tokenService, UserService<U, K> userService) {
    auth.setUser(user);

    String userType = user.getUserType() != null ? user.getUserType().getType() : "";
    var princ = TokenPrincaple.builder()//
        .tenantId("")//
        .userId(String.valueOf(user.getId()))//
        .userType(userType)//
        .guid(String.valueOf(guid))//
        .plt(String.valueOf(plt))//
        .build();

    auth.setAuthToken(tokenService.genLoginToken(princ, user.getSecretKey()));
    userService.onLogin(user.getUserType(), String.valueOf(user.getId()));
    return auth;
  }
}
