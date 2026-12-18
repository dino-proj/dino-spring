// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import cn.dinodev.spring.data.domain.TenantTableEntity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 表级租户实体：t_ledger_{tenant}。
 */
@Data
@Table(name = "t_ledger")
public class Ledger implements TenantTableEntity {

  @Id
  private Long id;

  private Long amount;
}
