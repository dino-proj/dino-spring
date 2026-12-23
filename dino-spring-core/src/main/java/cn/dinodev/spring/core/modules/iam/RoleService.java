// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 *
 * @author Cody Lu
 * @date 2022-05-04 22:42:20
 */

@Service
@RequiredArgsConstructor
public class RoleService extends ServiceBase<RoleEntityBase, Long> {

  private final RoleRepository roleRepository;

  @Override
  public DinoRepository<RoleEntityBase, Long> repository() {
    return roleRepository;
  }

}
