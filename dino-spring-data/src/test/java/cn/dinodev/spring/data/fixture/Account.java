// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.domain.Versioned;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 非租户、乐观锁实体，字符串主键。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table(name = "t_account")
public class Account extends EntityBase<String> implements Versioned {

  private static final long serialVersionUID = 1L;

  private Long balance;

  private Long version;
}
