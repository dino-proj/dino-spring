// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.token;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import tools.jackson.databind.json.JsonMapper;

import cn.dinodev.spring.commons.sys.Tenant;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.core.modules.login.config.LoginModuleProperties;
import cn.dinodev.spring.core.security.config.SecurityProperties;
import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.scope.DataScope;
import cn.dinodev.sql.builder.SelectSqlBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Token相关的服务
 *
 * @author Cody Lu
 */

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService extends ServiceBase<TokenEntityBase, String> {

  private final JsonMapper objectMapper;

  private final LoginModuleProperties loginModuleProperties;

  private final SecurityProperties securityProperties;

  private final TokenRepository tokenRepository;


  @Override
  public DinoRepository<TokenEntityBase, String> repository() {
    return this.tokenRepository;
  }

  /**
   * 生成登录Token
   *
   * @param princ 用户信息
   * @param secretKey 用户密钥，Token 为随机值，不再由密钥推导，仅为兼容保留
   * @return
   */
  public Token genLoginToken(TokenPrincaple princ, String secretKey) {
    return inTokenScope(princ, () -> doGenLoginToken(princ));
  }

  private Token doGenLoginToken(TokenPrincaple princ) {
    Optional<TokenEntityBase> dbOptional = this.repository().findById(this.generateTokenId(princ));
    TokenEntityBase token = this.newEntity();
    long time = System.currentTimeMillis();
    var accessToken = TokenSecrets.generate();
    var refreshToken = TokenSecrets.generate();
    token.setToken(this.toStored(accessToken));
    token.setRefreshToken(this.toStored(refreshToken));
    token.setExpiresIn(this.loginModuleProperties.getToken().getLoginTokenExpiresIn().toSeconds());
    token.setRefreshExpiresIn(this.loginModuleProperties.getToken().getRefreshTokenExpiresIn().toSeconds());
    TenantRowEntity.assign(token, princ.getTenantId());

    token.setId(this.generateTokenId(princ));
    token.setUserId(princ.getUserId());
    token.setUserType(princ.getUserType());
    token.setUpdateAt(new Date(time));

    if (dbOptional.isPresent()) {
      this.save(token);
    } else {
      this.tokenRepository.insert(token);
    }

    var tokenResult = this.projection(Token.class, token);
    tokenResult.setToken(accessToken);
    tokenResult.setRefreshToken(refreshToken);
    tokenResult.setPrinc(Base64.getUrlEncoder().encodeToString(this.objectMapper.writeValueAsBytes(princ)));
    tokenResult.setAuthHeaderName(this.securityProperties.getAuthHeaderName());
    return tokenResult;
  }

  /**
   * 清除 token refresh token
   *
   * @param princ
   */
  public void clearLoginToken(TokenPrincaple princ) {
    inTokenScope(princ, () -> this.removeById(this.generateTokenId(princ)));
  }

  /**
   * Token 按主体所属租户存取：有租户时以该租户身份执行；平台用户（无租户）以系统身份执行。
   */
  private <R> R inTokenScope(TokenPrincaple princ, Supplier<R> action) {
    if (StringUtils.isBlank(princ.getTenantId())) {
      return DataScope.runAsSystem("platform user token", action);
    }
    return DataScope.runAsTenant(princ.getTenantId(), action);
  }

  /**
   * 校验登录Token
   *
   * @param princ
   * @param token
   * @return
   */
  public boolean checkLoginToken(TokenPrincaple princ, String token) {
    var tokenEntity = inTokenScope(princ, () -> this.tokenRepository.findById(this.generateTokenId(princ)));
    // 不存在
    if (tokenEntity.isEmpty()) {
      return false;
    }
    var existingToken = tokenEntity.get();
    // 已过期
    if (isExpired(existingToken, existingToken.getExpiresIn()) || !TokenSecrets.matches(existingToken.getToken(), token)) {
      return false;
    }
    this.migrateToHashed(princ, existingToken);
    return true;
  }

  /**
   * 刷新Token
   *
   * @param princ
   * @param secretKey
   * @param refreshToken
   * @return
   */
  public Optional<Token> refreshLoginToken(TokenPrincaple princ, String secretKey, String refreshToken) {
    // 不同登录入口对空的租户、设备、平台分别存为 null 或空字符串，得到的 Token ID 不同，逐一匹配登录时的写法
    for (var candidate : blankVariants(princ)) {
      var existing = inTokenScope(candidate, () -> this.tokenRepository.findById(this.generateTokenId(candidate)));
      if (existing.isPresent() && !isExpired(existing.get(), existing.get().getRefreshExpiresIn())
          && TokenSecrets.matches(existing.get().getRefreshToken(), refreshToken)) {
        return Optional.ofNullable(this.genLoginToken(candidate, secretKey));
      }
    }
    return Optional.empty();
  }

  /** 原值排在最前；非空字段不变。 */
  private static List<TokenPrincaple> blankVariants(TokenPrincaple princ) {
    var variants = new ArrayList<TokenPrincaple>();
    for (var tenantId : blankVariants(princ.getTenantId())) {
      for (var guid : blankVariants(princ.getGuid())) {
        for (var plt : blankVariants(princ.getPlt())) {
          variants.add(TokenPrincaple.builder().tenantId(tenantId).userType(princ.getUserType())
              .userId(princ.getUserId()).guid(guid).plt(plt).build());
        }
      }
    }
    return variants;
  }

  private static List<String> blankVariants(String value) {
    if (StringUtils.isNotBlank(value)) {
      return List.of(value);
    }
    return value == null ? Arrays.asList(null, "") : Arrays.asList(value, null);
  }

  /**
   * 生成Token ID
   * @param princ 用户主体信息
   * @return 生成的Token ID字符串
   */
  public String generateTokenId(TokenPrincaple princ) {
    var idBuilder = new StringBuilder();
    idBuilder.append(princ.getTenantId()).append('_').append(princ.getUserId()).append('@').append(princ.getUserType());
    // 允许多设备登录，则增加设备ID作为Token ID的一部分。
    if (this.loginModuleProperties.isAllowMutiDeviceLogin()) {
      idBuilder.append('_').append(princ.getGuid()).append('@').append(princ.getPlt());
    } else {
      idBuilder.append('_').append(princ.getPlt());
    }
    if (log.isDebugEnabled()) {
      log.debug("token ID before md5() {}", idBuilder.toString());
    }
    // 计算MD5
    return new HmacUtils(HmacAlgorithms.HMAC_MD5, "dinospring")
        .hmacHex(idBuilder.toString().getBytes(StandardCharsets.UTF_8));
  }

  private String toStored(String token) {
    return this.loginModuleProperties.getToken().isStoreHashed() ? TokenSecrets.hash(token) : token;
  }

  /** 将明文入库的历史 token 转为摘要；过期时间按 updateAt 计算，因此保持不变。 */
  private void migrateToHashed(TokenPrincaple princ, TokenEntityBase entity) {
    if (!this.loginModuleProperties.getToken().isStoreHashed() || TokenSecrets.isHashed(entity.getToken())) {
      return;
    }
    try {
      inTokenScope(princ, () -> {
        var sql = this.tokenRepository.update().set("token", TokenSecrets.hash(entity.getToken()))
            .set("update_at", entity.getUpdateAt()).eq("id", entity.getId()).eq("token", entity.getToken());
        if (StringUtils.isNotEmpty(entity.getRefreshToken()) && !TokenSecrets.isHashed(entity.getRefreshToken())) {
          sql.set("refresh_token", TokenSecrets.hash(entity.getRefreshToken()));
        }
        return this.tokenRepository.execute(sql);
      });
    } catch (DataAccessException e) {
      log.warn("convert token {} to hashed form failed", entity.getId(), e);
    }
  }

  /**
   * 根据访问 Token 查找未过期的记录，兼容明文与摘要两种入库格式。
   *
   * <p>有当前租户时只在该租户内查找，否则跨租户查找，调用方需自行核对返回的租户。
   *
   * @param token 请求中的 Token（不含 princ 部分）
   * @param userType 用户类型
   * @return Token 记录，不存在或已过期时为空
   */
  public Optional<TokenEntityBase> findByToken(String token, String userType) {
    if (StringUtils.isBlank(token) || TokenSecrets.isHashed(token)) {
      return Optional.empty();
    }
    Supplier<Optional<TokenEntityBase>> query = () -> this.tokenRepository.findFirst(this.tokenRepository.select()
        .in("token", List.of(token, TokenSecrets.hash(token))).eq("user_type", userType));
    var found = DataScope.currentTenantId().isPresent() ? query.get()
        : DataScope.runAsSystem("find token record", query);
    return found.filter(entity -> !isExpired(entity, entity.getExpiresIn()));
  }

  private static boolean isExpired(TokenEntityBase entity, long expiresInSeconds) {
    return entity.getUpdateAt().getTime() + expiresInSeconds * 1000 < System.currentTimeMillis();
  }

  /**
   * 对token签名认证
   */
  public String siginParams(String secretKey, Map<String, String> params) {
    String oriStr = params.entrySet().stream().map(kv -> kv.getKey() + "=" + kv.getValue()).sorted()
        .collect(Collectors.joining("&"));
    String hmacSha1Hex = new HmacUtils(HmacAlgorithms.HMAC_SHA_1, secretKey).hmacHex(oriStr);
    if (log.isDebugEnabled()) {
      // 参数可能包含密码，只记录参数名
      log.debug("sign check: params={}", params.keySet());
    }
    return hmacSha1Hex;
  }

  /**
   * 用租户的秘钥验证参数签名
   *
   * @param tenant     租户
   * @param siginToken 待验证的签名
   * @param params     签名的参数
   * @param signTimeMS 签名的时间
   * @return
   */
  public boolean verifyParamSigin(Tenant tenant, String siginToken, Map<String, String> params, long signTimeMS) {
    return this.verifyParam(siginToken, params, signTimeMS, tenant.getSecretKey(),
        this.loginModuleProperties.getToken().getSignTokenExpiresIn().toSeconds());
  }

  /**
   * 用用户自己的秘钥验证签名
   *
   * @param <K>        用户的ID类型
   * @param user       用户
   * @param siginToken 待验证的签名
   * @param params     签名的参数
   * @param signTimeMS 签名的时间
   * @return
   */
  public <K extends Serializable> boolean verifyParamSigin(User<K> user, String siginToken, Map<String, String> params,
      long signTimeMS) {
    return this.verifyParam(siginToken, params, signTimeMS, user.getSecretKey(),
        this.loginModuleProperties.getToken().getSignTokenExpiresIn().toSeconds());
  }

  private boolean verifyParam(String siginToken, Map<String, String> params, long signTimeMS, String secretKey,
      long siginTtlSecondes) {

    long currentTime = System.currentTimeMillis();
    if (Math.abs(currentTime - signTimeMS) > siginTtlSecondes * 1000) {
      if (log.isDebugEnabled()) {
        log.debug("token is expired， token:{}", siginToken);
      }
      return false;
    }
    if (StringUtils.isEmpty(siginToken)) {
      return false;
    }
    var hmacSha1Hex = this.siginParams(secretKey, params);

    return TokenSecrets.constantTimeEquals(hmacSha1Hex, siginToken);
  }

  /**
   * 注销用户时，删除用户的所有Token
   * @param userId
   * @param userType
   * @return
   */
  public void clearUserToken(String userId, String userType) {
    DataScope.runAsSystem("clear all tokens of a user", () -> tokenRepository
        .deleteWhere(w -> w.eq("user_id", userId).eq("user_type", userType)));
  }

  /**
  * 清除指定用户的所有令牌，除了当前使用的令牌
  *
  * @param userId   用户ID，用于标识特定用户
  * @param userType 用户类型，用于区分不同类型的用户（如管理员、普通用户等）
  * @param exceptToken    当前需要保留的令牌，该令牌不会被删除
  *
  */
  public void clearUserTokenExcept(String userId, String userType, String exceptToken) {
    DataScope.runAsSystem("clear other tokens of a user", () -> {
      SelectSqlBuilder sqlBuilder = tokenRepository.select().eq("user_id", userId).eq("user_type", userType);
      List<TokenEntityBase> list = tokenRepository.list(sqlBuilder);
      list.stream().filter(t -> !TokenSecrets.matches(t.getToken(), exceptToken))
          .forEach(t -> tokenRepository.deleteById(t.getId()));
    });
  }
}
