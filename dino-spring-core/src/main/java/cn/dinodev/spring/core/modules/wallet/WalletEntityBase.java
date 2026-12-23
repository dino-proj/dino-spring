package cn.dinodev.spring.core.modules.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldNameConstants;
import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.domain.Versioned;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/**
 * 钱包实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_wallet}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 * 建议的索引：唯一索引 owner_id,type。
 *
 * @author Cody Lu
 * @date 2022-03-01 20:54:29
 */

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@FieldNameConstants
@MappedSuperclass
public abstract class WalletEntityBase extends EntityBase<Long> implements Versioned {

  @Schema(description = "钱包Owner Id")
  @Column(name = "owner_id", nullable = false)
  private String ownerId;

  @Schema(description = "钱包类型")
  @Column(name = "type", nullable = false)
  private String type;

  @Schema(description = "钱包余额", defaultValue = "0")
  @Column(name = "balance", nullable = false)
  private Long balance = 0L;

  @Schema(description = "钱包支出", defaultValue = "0")
  @Column(name = "disburse", nullable = false)
  private Long disburse = 0L;

  @Schema(description = "锁定金额", defaultValue = "0")
  @Column(name = "lock_balance", nullable = false)
  private Long lockBalance = 0L;

  @Schema(description = "版本号")
  @Column(name = "version", nullable = false)
  private Long version = 0L;

}
