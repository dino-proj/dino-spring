// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.split.entity;

import cn.dinodev.spring.data.split.repository.SplitRepositories.SplitBase;
import jakarta.persistence.Table;

/**
 * 与仓库不在同一个包的实体。
 */
@Table(name = "t_split")
public class SplitEntity extends SplitBase {
  private static final long serialVersionUID = 1L;
}
