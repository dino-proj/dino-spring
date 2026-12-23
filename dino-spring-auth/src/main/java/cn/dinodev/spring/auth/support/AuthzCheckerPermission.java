// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.auth.support;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.aopalliance.intercept.MethodInvocation;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.core.annotation.AnnotatedElementUtils;

import cn.dinodev.spring.auth.Permission;
import cn.dinodev.spring.auth.annotation.CheckIgnore;
import cn.dinodev.spring.auth.annotation.CheckPermission;
import cn.dinodev.spring.auth.annotation.CheckResource;
import cn.dinodev.spring.auth.annotation.Logic;
import cn.dinodev.spring.auth.session.AuthSession;
import cn.dinodev.spring.commons.function.Predicates;
import lombok.Data;

/**
 * 用户权限校验器
 * @author Cody Lu
 * @date 2022-04-09 15:27:04
 */

public class AuthzCheckerPermission extends AbstractAuthzChecker<CheckPermission, List<Predicate<AuthSession>>> {

  /**
   * 创建权限检查器
   *
   * <p>初始化权限验证器，设置处理的注解类型为 {@link CheckPermission}，
   * 并支持通过 {@link CheckIgnore.Type#PERMISSION} 忽略检查。</p>
   */
  public AuthzCheckerPermission() {
    super(CheckPermission.class, CheckIgnore.Type.PERMISSION);
  }

  @Override
  protected List<Predicate<AuthSession>> getMethodInvocationMeta(MethodInvocation mi,
      Collection<CheckPermission> annosInClass, Collection<CheckPermission> annosInMethod) {
    var resourceAnno = AnnotatedElementUtils.getMergedAnnotation(mi.getThis().getClass(), CheckResource.class);

    var resourceConfig = ResourceConfig.of(resourceAnno);

    return Stream.concat(annosInClass.stream(), annosInMethod.stream())
        .map(t -> this.makeAnnoPredicate(t, resourceConfig)).collect(
            Collectors.toList());

  }

  @Override
  protected boolean isPermmited(AuthSession session, MethodInvocation mi,
      List<Predicate<AuthSession>> predicates) {
    if (session == null) {
      return false;
    }
    for (var predicate : predicates) {
      if (!predicate.test(session)) {
        return false;
      }
    }
    return true;
  }

  private Predicate<AuthSession> makeAnnoPredicate(CheckPermission permissionAnno, ResourceConfig resourceConfig) {
    var rules = Arrays.asList(permissionAnno.value()).stream().filter(StringUtils::isNotBlank)
        .collect(Collectors.toList());
    if (rules.isEmpty()) {
      throw new IllegalArgumentException("@CheckPermission.value must have at least one rule");
    }
    var predicates = rules.stream().map(t -> makePermissionPredicate(t, resourceConfig.getResourceName()))
        .collect(Collectors.toList());

    var subjectTypes = permissionAnno.subjectType().length > 0 ? permissionAnno.subjectType()
        : resourceConfig.getSubjectTypes();
    var exclueSubjectTypes = permissionAnno.exclueSubjectTypes().length > 0 ? permissionAnno.exclueSubjectTypes()
        : resourceConfig.getExclueSubjectTypes();
    var exclueRoles = permissionAnno.exclueRoles().length > 0 ? permissionAnno.exclueRoles()
        : resourceConfig.getExclueRoles();
    if (predicates.size() == 1) {
      return new PermissionAnnoPredicate(predicates.get(0), subjectTypes, exclueSubjectTypes, exclueRoles);
    }
    if (Logic.ALL == permissionAnno.logic()) {
      return new PermissionAnnoPredicate(Predicates.and(predicates), subjectTypes, exclueSubjectTypes, exclueRoles);
    } else {
      return new PermissionAnnoPredicate(Predicates.or(predicates), subjectTypes, exclueSubjectTypes, exclueRoles);
    }

  }

  /**
   * 根据权限规则生成权限校验器
   * @param rule 权限规则, @{@link CheckPermission#value()}
   * @param resourceName
   * @return
   */
  public static Predicate<Collection<Permission>> makePermissionPredicate(String permission, String resourceName) {
    var containsAny = StringUtils.contains(permission, '|');
    var containsAll = StringUtils.contains(permission, '&');
    if (containsAny && containsAll) {
      throw new IllegalArgumentException("CheckPermission can't contain both '|' and '&'");
    }
    if (containsAny) {
      var permissions = StringUtils.split(permission, '|');
      return Predicates.or(Arrays.stream(permissions).filter(StringUtils::isNotBlank)
          .map(t -> makeSinglePredicate(t, resourceName)).collect(Collectors.toList()));

    }
    if (containsAll) {
      var permissions = StringUtils.split(permission, '&');
      return Predicates.and(Arrays.stream(permissions).filter(StringUtils::isNotBlank)
          .map(t -> makeSinglePredicate(t, resourceName)).collect(Collectors.toList()));
    }

    return makeSinglePredicate(permission, resourceName);

  }

  private static Predicate<Collection<Permission>> makeSinglePredicate(String permission, String resourceName) {
    permission = StringUtils.trim(permission);
    if (Strings.CS.startsWith(permission, ":")) {
      if (StringUtils.isBlank(resourceName)) {
        throw new IllegalArgumentException(
            "@CheckPermission(" + permission + ") can't start with ':' without @CheckResource specified.");
      }
      permission = resourceName + permission;
    }
    return new PermissionPredicate(permission);
  }

  /**
   * 权限谓词，用于检查权限集合中是否包含指定的权限
   */
  public static class PermissionPredicate implements Predicate<Collection<Permission>> {

    private final WildcardPermission permission;

    /**
     * 创建权限谓词
     * @param permission 要检查的权限字符串
     */
    public PermissionPredicate(String permission) {
      this.permission = WildcardPermission.of(permission);
    }

    @Override
    public boolean test(Collection<Permission> permissions) {
      if (CollectionUtils.isEmpty(permissions)) {
        return false;
      }
      return permissions.stream()
          .anyMatch(t -> t.implies(this.permission));
    }
  }

  /**
   * 权限注解谓词，基于注解配置检查用户会话的权限
   */
  private static class PermissionAnnoPredicate implements Predicate<AuthSession> {

    private final Predicate<Collection<Permission>> permission;
    private final Set<String> subjectTypes;
    private final Set<String> exclueSubjectTypes;
    private final Set<String> exclueRoles;

    /**
     * 创建权限注解谓词
     * @param permission 权限检查谓词
     * @param subjectTypes 适用的用户类型
     * @param exclueSubjectTypes 排除的用户类型
     * @param exclueRoles 排除的角色
     */
    public PermissionAnnoPredicate(Predicate<Collection<Permission>> permission, String[] subjectTypes,
        String[] exclueSubjectTypes, String[] exclueRoles) {
      this.permission = permission;
      this.subjectTypes = new HashSet<>(Arrays.asList(subjectTypes));
      this.exclueSubjectTypes = new HashSet<>(Arrays.asList(exclueSubjectTypes));
      this.exclueRoles = new HashSet<>(Arrays.asList(exclueRoles));
    }

    @Override
    public boolean test(AuthSession session) {
      // check if user type is exclued, return true
      var userType = session.getSubjectType();
      if (this.exclueSubjectTypes.contains(userType)) {
        return true;
      }

      // check if user role is exclued, return true
      var userRoles = session.getSubjectRoles();
      if (CollectionUtils.isNotEmpty(userRoles) && this.exclueRoles.stream().anyMatch(userRoles::contains)) {
        return true;
      }

      // check user type
      if (Objects.isNull(userType) || !this.subjectTypes.isEmpty() && !this.subjectTypes.contains(userType)) {
        return false;
      }

      // test permission
      return this.permission.test(session.getSubjectPermissions());
    }
  }

  /**
   * 资源配置类，用于封装 {@link CheckResource} 注解的配置信息
   */
  @Data
  private static final class ResourceConfig {
    private String resourceName;
    private String[] exclueRoles = {};
    private String[] exclueSubjectTypes = {};
    private String[] subjectTypes = {};

    /**
     * 从 {@link CheckResource} 注解创建资源配置
     * @param resourceAnno 资源注解，可以为null
     * @return 资源配置实例
     */
    public static ResourceConfig of(CheckResource resourceAnno) {
      var config = new ResourceConfig();
      if (Objects.nonNull(resourceAnno)) {
        config.setResourceName(resourceAnno.name());
        config.setExclueRoles(resourceAnno.exclueRoles());
        config.setExclueSubjectTypes(resourceAnno.exclueSubjectTypes());
        config.setSubjectTypes(resourceAnno.subjectType());
      }
      return config;
    }
  }

}
