package cn.dinodev.spring.core.modules.wallet;

import java.io.Serializable;


import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldNameConstants;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 * 钱包流水实体基类，应用继承后对应的仓库与服务才可用，表名约定为 {@code sys_wallet_bills}。
 * <p>
 * 需要按租户隔离时再实现 {@link cn.dinodev.spring.data.domain.TenantRowEntity}，不实现则所有数据共用。
 * 建议的索引：索引 account_id。
 *
 * @author Cody Lu
 * @date 2022-03-01 01:40:42
 */

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@FieldNameConstants
@MappedSuperclass
public abstract class WalletBillEntityBase extends EntityBase<Long> {

  @Schema(description = "账户ID")
  @Column(name = "account_id", nullable = false)
  private Long accountId;

  @Schema(description = "变动数量，正数表示增加，负数表示减少")
  @Column(name = "amount", nullable = false)
  private Long amount;

  @Schema(description = "是否为冻结")
  @Column(name = "is_lock", nullable = false)
  private Boolean isLock;

  @Schema(description = "变动后的余额")
  @Column(name = "balance", nullable = false)
  private Long balance;

  @Schema(description = "变动说明")
  @Column(name = "mark", nullable = true, length = 256)
  private String mark;

  @Schema(description = "交易类型")
  @Column(name = "order_type", nullable = true)
  private String orderType;

  @Schema(description = "订单信息")
  @Column(name = "order", nullable = true, columnDefinition = "jsonb")
  private Serializable order;

}
