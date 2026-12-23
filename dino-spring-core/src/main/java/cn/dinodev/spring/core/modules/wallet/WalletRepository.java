package cn.dinodev.spring.core.modules.wallet;

import java.util.Map;
import java.util.Optional;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 * @date 2022-03-09 02:22:33
 */

public interface WalletRepository
    extends DinoRepository<WalletEntityBase, Long> {

  /**
   * 乐观锁更新余额
   *
   * @param accountId 账户ID
   * @param balance 新余额
   * @param oldVersion 当前版本
   * @return 影响行数
   */
  default int updateBalance(Long accountId, Long balance, Long oldVersion) {
    return updateByIdWithVersion(accountId, Map.of("balance", balance), oldVersion) ? 1 : 0;
  }

  /**
   * 按所有者与钱包类型查询钱包
   *
   * @param ownerId 所有者
   * @param walletType 钱包类型
   * @return 钱包
   */
  default Optional<WalletEntityBase> findByOwnerId(String ownerId, String walletType) {
    return findFirst(select().eq(column("owner_id"), ownerId).eq(column("type"), walletType));
  }
}
