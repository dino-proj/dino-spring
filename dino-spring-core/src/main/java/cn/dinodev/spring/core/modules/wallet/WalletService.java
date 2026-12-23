package cn.dinodev.spring.core.modules.wallet;

import java.time.Duration;
import java.util.Map;

import cn.dinodev.spring.commons.page.Page;
import cn.dinodev.spring.commons.page.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cn.dinodev.spring.commons.promise.Promise;
import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.utils.Assert;
import cn.dinodev.spring.commons.utils.TaskUtils;
import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import cn.dinodev.spring.data.repository.DinoRepository;

import lombok.RequiredArgsConstructor;

/**
 *
 * @author Cody Lu
 * @date 2022-03-07 17:55:44
 */

@Service
@RequiredArgsConstructor
public class WalletService
    extends ServiceBase<WalletEntityBase, Long> {

  private final Duration nap = Duration.ofMillis(100);

  private final WalletRepository walletRepository;

  private final WalletBillRepository walletBillRepository;

  @Override
  public DinoRepository<WalletEntityBase, Long> repository() {
    return walletRepository;
  }

  /**
   * 根据所有者获取或创建钱包账户
   *
   * @param tenantId 租户ID
   * @param ownerId 所有者ID
   * @param walletType 钱包类型
   * @return 钱包实体
   */
  public WalletEntityBase getOrCreateAccountByOwner(String tenantId, String ownerId, WalletType walletType) {
    return walletRepository.findByOwnerId(ownerId, walletType.getName()).orElseGet(() -> {
      var wallet = newEntity();
      wallet.setOwnerId(ownerId);
      wallet.setType(walletType.getName());
      TenantRowEntity.assign(wallet, tenantId);
      return this.save(wallet);
    });

  }

  /**
   * 列出钱包账单
   *
   * @param tenantId 租户ID
   * @param accountId 账户ID
   * @param page 分页参数
   * @return 钱包账单分页结果
   */
  public Page<WalletBillEntityBase> listBills(String tenantId, Long accountId, PageRequest page) {
    return listBills(tenantId, accountId, page, walletBillRepository.entityClass());
  }

  /**
   * 列出钱包账单（指定返回类型）
   *
   * @param <T> 返回类型
   * @param tenantId 租户ID
   * @param accountId 账户ID
   * @param page 分页参数
   * @param cls 返回类型的Class
   * @return 指定类型的钱包账单分页结果
   */
  public <T> Page<T> listBills(String tenantId, Long accountId, PageRequest page, Class<T> cls) {
    var sql = walletBillRepository.select();
    sql.eq("account_id", accountId);
    sql.orderBy("create_at", false);
    return walletBillRepository.page(sql, page, cls);
  }

  /**
   * 更新账户余额
   *
   * @param tenantId 租户ID
   * @param accountId 账户ID
   * @param change 余额变动金额
   * @param bill 钱包账单实体
   * @return 是否更新成功
   */
  @Transactional(rollbackFor = Exception.class)
  public boolean updateBalance(String tenantId, Long accountId, Long change, WalletBillEntityBase bill) {
    //最大重试5次
    Promise<Boolean> ret = TaskUtils.exec(() -> {
      var account = walletRepository.findById(accountId).orElse(null);
      Assert.notNull(account, Status.CODE.FAIL_NOT_FOUND);
      Assert.isTrue(Code.STATUS.OK.eq(account.getStatus()), Status.CODE.FAIL_INVALID_STAUS);

      var newBalance = account.getBalance() + change;
      Assert.isTrue(newBalance >= 0, Status.fail("账户余额不足"));

      Map<String, Object> map;
      if (change < 0) {
        map = Map.of(WalletEntityBase.Fields.balance, newBalance, WalletEntityBase.Fields.disburse,
            account.getDisburse() - change);
      } else {
        map = Map.of(WalletEntityBase.Fields.balance, newBalance);
      }
      if (repository().updateByIdWithVersion(accountId, map,
          account.getVersion())) {
        bill.setIsLock(false);
        bill.setAccountId(accountId);
        bill.setAmount(change);
        bill.setBalance(newBalance);

        walletBillRepository.insert(bill);
        return true;
      } else {
        return false;
      }
    }, Boolean::valueOf, 5, nap, RuntimeException.class);

    return ret.getOrElse(false);
  }

  /**
   * 锁定账户余额
   *
   * @param tenantId 租户ID
   * @param accountId 账户ID
   * @param amount 锁定金额
   * @param bill 钱包账单实体
   * @return 是否锁定成功
   */
  @Transactional(rollbackFor = Exception.class)
  public boolean lockBalance(String tenantId, Long accountId, Long amount, WalletBillEntityBase bill) {
    Assert.isTrue(amount > 0L, Status.fail("锁定金额须>0"));
    //最大重试5次
    Promise<Boolean> ret = TaskUtils.exec(() -> {
      var account = walletRepository.findById(accountId).orElse(null);
      Assert.notNull(account, Status.CODE.FAIL_NOT_FOUND);
      Assert.isTrue(Code.STATUS.OK.eq(account.getStatus()), Status.CODE.FAIL_INVALID_STAUS);

      var newBalance = account.getBalance() - amount;
      Assert.isTrue(newBalance >= 0L, Status.fail("账户余额不足"));

      if (repository().updateByIdWithVersion(accountId, Map.of(WalletEntityBase.Fields.lockBalance,
          account.getLockBalance() + amount, WalletEntityBase.Fields.balance, newBalance), account.getVersion())) {
        bill.setIsLock(true);
        bill.setAccountId(accountId);
        bill.setAmount(-1 * amount);
        bill.setBalance(newBalance);
        walletBillRepository.insert(bill);
        return true;
      } else {
        return false;
      }
    }, Boolean::valueOf, 5, nap, RuntimeException.class);
    return ret.getOrElse(false);
  }

}