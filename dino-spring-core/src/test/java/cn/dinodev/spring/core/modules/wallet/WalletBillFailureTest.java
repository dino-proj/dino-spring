// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.wallet;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import cn.dinodev.spring.core.it.TenantEntities.WalletBillEntity;
import cn.dinodev.spring.core.it.TenantEntities.WalletEntity;

@DisplayName("钱包：账单写入失败")
class WalletBillFailureTest {

  @Test
  @DisplayName("异常向外抛出以回滚事务，不会重试而重复变更余额")
  void billFailurePropagates() {
    final WalletRepository wallets = mock(WalletRepository.class);
    final WalletBillRepository bills = mock(WalletBillRepository.class);
    final WalletEntity wallet = new WalletEntity();
    wallet.setId(1L);
    wallet.setBalance(100L);
    when(wallets.findById(1L)).thenReturn(Optional.of(wallet));
    when(wallets.updateByIdWithVersion(any(), anyMap(), any())).thenReturn(true);
    when(bills.insert(any(WalletBillEntityBase.class))).thenThrow(new DataIntegrityViolationException("bill"));
    final WalletService service = new WalletService(wallets, bills);

    final var bill = new WalletBillEntity();
    assertThrows(DataIntegrityViolationException.class, () -> service.updateBalance("ta", 1L, 10L, bill));
    verify(wallets, times(1)).updateByIdWithVersion(any(), anyMap(), any());
  }
}
