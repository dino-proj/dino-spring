// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.audit;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 *
 * @author Cody Lu
 */

@Service
@RequiredArgsConstructor
public class AuditLogService extends ServiceBase<AuditLogEntityBase, Long> {

  private final AuditLogRepository auditLogRepository;

  @Override
  public DinoRepository<AuditLogEntityBase, Long> repository() {
    return auditLogRepository;
  }

}
