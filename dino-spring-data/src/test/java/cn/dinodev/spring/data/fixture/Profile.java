// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import cn.dinodev.spring.data.domain.TenantSchemaEntity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * Schema 级租户实体：{tenant}.t_profile。
 */
@Data
@Table(name = "t_profile")
public class Profile implements TenantSchemaEntity {

  @Id
  private Long id;

  private String nick;
}
