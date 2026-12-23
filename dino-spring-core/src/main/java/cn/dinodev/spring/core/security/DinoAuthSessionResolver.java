// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.security;

import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpHeaders;

import cn.dinodev.spring.auth.Permission;
import cn.dinodev.spring.auth.session.AuthInfoProvider;
import cn.dinodev.spring.auth.session.AuthSession;
import cn.dinodev.spring.auth.session.AuthSessionResolver;
import cn.dinodev.spring.commons.context.DinoContext;
import cn.dinodev.spring.commons.function.Suppliers;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.sys.User;
import cn.dinodev.spring.commons.utils.Assert;
import cn.dinodev.spring.core.security.DinoAuthSessionResolver.DinoAuthSession;
import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.core.sys.tenant.TenantService;
import cn.dinodev.spring.core.sys.token.Token;
import cn.dinodev.spring.core.sys.token.TokenPrincaple;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.UserServiceProvider;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 *
 * @author Cody Lu
 * @date 2022-04-10 18:56:55
 */

@Slf4j
public class DinoAuthSessionResolver implements AuthSessionResolver<DinoAuthSession> {

  private final TokenService tokenService;

  private final TenantService tenantService;

  private final UserServiceProvider userServiceProvider;

  private final JsonMapper objectMapper;

  private final DinoContext context;

  private final AuthInfoProvider<User<?>> authzInfoProvider;

  /** 标准认证头部的 Bearer 前缀。 */
  private static final String BEARER_PREFIX = "Bearer ";

  @Getter
  private final String authHeader;

  private final boolean bearerEnabled;

  /**
   * 构造认证会话解析器
   *
   * @param authHeader 自定义认证头部名称
   * @param bearerEnabled 是否接受标准的 {@code Authorization: Bearer <token>}（优先于自定义头部）
   * @param tokenService Token 服务
   * @param tenantService 租户服务
   * @param userServiceProvider 用户服务
   * @param objectMapper 解析 princ 的 JsonMapper
   * @param context 请求上下文
   * @param authzInfoProvider 权限信息
   */
  public DinoAuthSessionResolver(String authHeader, boolean bearerEnabled, TokenService tokenService,
      TenantService tenantService, UserServiceProvider userServiceProvider, JsonMapper objectMapper, DinoContext context,
      AuthInfoProvider<User<?>> authzInfoProvider) {
    this.authHeader = authHeader;
    this.bearerEnabled = bearerEnabled;
    this.tokenService = tokenService;
    this.tenantService = tenantService;
    this.userServiceProvider = userServiceProvider;
    this.objectMapper = objectMapper;
    this.context = context;
    this.authzInfoProvider = authzInfoProvider;
  }

  /**
   * 提取认证凭据：优先 {@code Authorization: Bearer <token>}，其次自定义头部。
   *
   * @param request 请求
   * @return 凭据，不存在时为 null
   */
  public String extractCredential(HttpServletRequest request) {
    var bearer = this.bearerEnabled ? bearerCredential(request.getHeader(HttpHeaders.AUTHORIZATION)) : null;
    if (bearer != null) {
      return bearer;
    }
    var custom = request.getHeader(this.getAuthHeader());
    return StringUtils.isBlank(custom) ? null : custom.trim();
  }

  private static String bearerCredential(String authorization) {
    if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
      return null;
    }
    var credential = authorization.substring(BEARER_PREFIX.length()).trim();
    return credential.isEmpty() ? null : credential;
  }

  @Override
  public DinoAuthSession resolveSession(HttpServletRequest request) {
    String authzHeader = this.extractCredential(request);

    if (StringUtils.isBlank(authzHeader)) {
      return null;
    }

    var prinStr = Token.extractPrinc(authzHeader);
    var tokenStr = Token.extractToken(authzHeader);

    var princ = this.parsePrinc(prinStr);
    if (princ == null) {
      return null;
    }

    log.info("req http:{}", request.getRequestURL());
    // 验证token是否有效
    Assert.isTrue(this.tokenService.checkLoginToken(princ, tokenStr), Status.CODE.FAIL_INVALID_AUTH_TOKEN);

    // 获取用户Service
    var userType = this.userServiceProvider.resolveUserType(princ.getUserType());
    Assert.notNull(userType, "user type not found");
    var userService = this.userServiceProvider.resolveUserService(userType);
    // 获取用户信息
    var user = userService.getUserById(userType, princ.getUserId()).orElse(null);
    Assert.notNull(user, Status.CODE.FAIL_USER_NOT_EXIST);
    if (!Code.STATUS.OK.getName().equalsIgnoreCase(user.getStatus())) {
      // 按未登录处理，使客户端清除登录态并回到登录页
      log.warn("user {} of type {} is not active, token rejected", princ.getUserId(), princ.getUserType());
      return null;
    }

    if (StringUtils.isNotBlank(princ.getTenantId())) {
      // 检查租户是否存在
      var tenant = this.tenantService.findTenantById(princ.getTenantId());
      Assert.notNull(tenant, "tenant[id={}] not found", princ.getTenantId());
    }
    // URL 中的租户在 MVC 拦截器中才解析，由 TenantSupportInterceptor 与此处绑定的租户比对
    var boundTenantId = userType.isTenantUser()
        ? StringUtils.firstNonBlank(princ.getTenantId(), user.getTenantId())
        : null;
    // 用tokenId作为sessionId
    var sessionId = this.tokenService.generateTokenId(princ);
    var session = new DinoAuthSession(sessionId, user, this.authzInfoProvider, boundTenantId);
    // 全部校验通过后才写入线程上下文，避免失败的请求把用户遗留在线程中
    this.context.currentUser(user);
    return session;
  }

  /** 解析凭据中的主体信息，格式不正确时返回 null，按未登录处理。 */
  private TokenPrincaple parsePrinc(String princ) {
    try {
      return this.objectMapper.readValue(Base64.getUrlDecoder().decode(princ), TokenPrincaple.class);
    } catch (JacksonException | IllegalArgumentException e) {
      log.warn("malformed auth credential: {}", e.getMessage());
      return null;
    }
  }

  @Override
  public void closeSession(HttpServletRequest request, Object session) {
    // 将当前登录用户清空
    this.context.currentUser(null);
  }

  /**
   * Dino 认证会话实现
   * <p>封装了用户认证信息、权限和角色信息的会话对象</p>
   *
   * @author Cody Lu
   * @date 2022-03-07
   */
  public static class DinoAuthSession implements AuthSession {

    private final String sessionId;

    private final User<?> user;

    private final Supplier<List<Permission>> permissions;

    private final Supplier<Set<String>> roles;

    private final String boundTenantId;

    /**
     * @param user
     */
    public DinoAuthSession(String sessionId, User<?> user, AuthInfoProvider<User<?>> authInfoService) {
      this(sessionId, user, authInfoService, null);
    }

    /**
     * @param sessionId 会话 ID
     * @param user 用户
     * @param authInfoService 权限信息
     * @param boundTenantId 绑定的租户，不限制时为 null
     */
    public DinoAuthSession(String sessionId, User<?> user, AuthInfoProvider<User<?>> authInfoService,
        String boundTenantId) {
      this.sessionId = sessionId;
      this.user = user;
      this.boundTenantId = boundTenantId;
      this.permissions = Suppliers.<List<Permission>>lazy(
          () -> {
            var perms = authInfoService.getPermissions(user);
            if (Objects.isNull(perms)) {
              return List.of();
            }
            return List.copyOf(perms);
          });

      this.roles = Suppliers.lazy(() -> new HashSet<>(authInfoService.getRoles(user)));
    }

    @Override
    public String getSessionId() {
      return this.sessionId;
    }

    @Override
    public String getBoundTenantId() {
      return this.boundTenantId;
    }

    @Override
    public boolean isLogin() {
      return Objects.nonNull(this.user);
    }

    @Override
    public boolean isLoginAs(String subjectType) {
      return this.isLogin() && this.user.getUserType().getType().equals(subjectType);
    }

    @Override
    public String getSubjectId() {
      return Objects.isNull(this.user) ? null : this.user.getId().toString();
    }

    @Override
    public String getSubjectType() {
      if (this.isLogin()) {
        return this.user.getUserType().getType();
      }
      return null;
    }

    @Override
    public Collection<String> getSubjectRoles() {
      if (this.isLogin()) {
        return this.roles.get();
      }
      return Collections.emptyList();
    }

    @Override
    public Collection<Permission> getSubjectPermissions() {
      if (this.isLogin()) {
        return this.permissions.get();
      }
      return Collections.emptyList();
    }

  }

}
