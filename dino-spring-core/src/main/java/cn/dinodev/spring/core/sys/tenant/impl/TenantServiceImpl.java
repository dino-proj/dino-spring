// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.tenant.impl;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.core.sys.tenant.TenantEntity;
import cn.dinodev.spring.core.sys.tenant.TenantRepository;
import cn.dinodev.spring.core.sys.tenant.TenantService;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 *
 * @author Cody Lu
 */

@Service("tenantService")
@RequiredArgsConstructor
public class TenantServiceImpl extends ServiceBase<TenantEntity, String> implements TenantService {
  private final TenantRepository tRepository;

  @Override
  public DinoRepository<TenantEntity, String> repository() {
    return tRepository;
  }

  @Override
  public TenantRepository tenantRepository() {
    return tRepository;
  }

}
