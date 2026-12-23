// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.it;

import cn.dinodev.spring.core.modules.framework.LayoutEntityBase;
import cn.dinodev.spring.core.modules.framework.PageEntityBase;
import cn.dinodev.spring.core.modules.iam.PermissionEntityBase;
import cn.dinodev.spring.core.modules.iam.RoleEntityBase;
import cn.dinodev.spring.core.modules.iam.UserRoleEntityBase;
import cn.dinodev.spring.core.modules.scope.ScopeEntityBase;
import cn.dinodev.spring.core.modules.task.TaskEntityBase;
import cn.dinodev.spring.core.modules.wallet.WalletBillEntityBase;
import cn.dinodev.spring.core.modules.wallet.WalletEntityBase;
import cn.dinodev.spring.core.sys.audit.AuditLogEntityBase;
import cn.dinodev.spring.core.sys.dictionary.DictItemEntityBase;
import cn.dinodev.spring.core.sys.dictionary.DictionaryEntityBase;
import cn.dinodev.spring.core.sys.token.TokenEntityBase;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 多租户应用对框架实体的定义：继承基类并实现 {@link TenantRowEntity}。
 */
public final class TenantEntities {

  private TenantEntities() {
  }

  /** sys_token。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_token")
  public static class TokenEntity extends TokenEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** iam_role。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "iam_role")
  public static class RoleEntity extends RoleEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** iam_user_role。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "iam_user_role")
  public static class UserRoleEntity extends UserRoleEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** iam_resource。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "iam_resource")
  public static class PermissionEntity extends PermissionEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_scope。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_scope")
  public static class ScopeEntity extends ScopeEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_task。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_task")
  public static class TaskEntity extends TaskEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_dictionary。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_dictionary")
  public static class DictionaryEntity extends DictionaryEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_dictionary_item。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_dictionary_item")
  public static class DictItemEntity extends DictItemEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_auditlog。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_auditlog")
  public static class AuditLogEntity extends AuditLogEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_frame_layout。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_frame_layout")
  public static class LayoutEntity extends LayoutEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_frame_page。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_frame_page")
  public static class PageEntity extends PageEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_wallet。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_wallet")
  public static class WalletEntity extends WalletEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** sys_wallet_bills。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_wallet_bills")
  public static class WalletBillEntity extends WalletBillEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }
}
