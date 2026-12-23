package cn.dinodev.spring.core.modules.wallet;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * @Author: Jack Liu
 * @Date: 2022/6/16 16:23
 */
@Service
@RequiredArgsConstructor
public class WalletBillService extends ServiceBase<WalletBillEntityBase, Long> {

  private final WalletBillRepository walletBillRepository;

  @Override
  public DinoRepository<WalletBillEntityBase, Long> repository() {
    return walletBillRepository;
  }
}
