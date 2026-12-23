// Copyright 2025 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.framework;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * @Author: Jack
 * @Date: 2021/11/24 10:13
 */
@Service
@RequiredArgsConstructor
public class LayoutService extends ServiceBase<LayoutEntityBase, Long> {

  private final LayoutRepository layoutRepository;

  @Override
  public DinoRepository<LayoutEntityBase, Long> repository() {
    return layoutRepository;
  }
}
