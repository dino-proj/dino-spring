package cn.dinodev.spring.core.modules.wallet;

import java.util.Optional;

import cn.dinodev.spring.data.dao.CrudRepositoryBase;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author Cody Lu
 * @date 2022-03-09 02:22:33
 */

public interface WalletRepository
    extends CrudRepositoryBase<WalletEntity, Long> {

  /**
   * 更新账号余额
   * @param accountId 账号id
   * @param balance 余额
   * @param oldVersion 旧版本号
   * @param newVersion 新版本号
   * @return
   */
  @Modifying
  @Transactional(rollbackFor = Exception.class)
  @Query("UPDATE sys_wallet SET balance = :balance, version = version + 1 WHERE id = :accountId AND version = :oldVersion")
  int updateBalance(Long accountId, Long balance, Long oldVersion);

  /**
   * 通过钱包所有者id查询钱包信息
   * @param ownerId
   * @param walletType
   * @return
   */
  @Query("SELECT * FROM sys_wallet WHERE owner_id = :ownerId AND type = :walletType")
  Optional<WalletEntity> findByOwnerId(String ownerId, String walletType);
}
