// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.controller;

import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.util.ClassUtils;

import cn.dinodev.spring.commons.context.ContextHelper;
import lombok.experimental.UtilityClass;

/**
 * 获取控制器在容器中的代理对象，用于让自调用的方法也经过权限等切面。
 *
 * @author Cody Lu
 * @since 2026-12-22
 */
@UtilityClass
class ControllerProxies {

  /**
   * @param controller 控制器实例（通常是 this）
   * @return 容器中的同一控制器；找不到时抛异常，而不是退回到不经过切面的调用
   */
  @SuppressWarnings("unchecked")
  static <T> T of(final T controller) {
    final Class<?> type = ClassUtils.getUserClass(controller);
    return (T) ContextHelper.getApplicationContext().getBeanProvider(type).stream()
        .filter(bean -> AopProxyUtils.ultimateTargetClass(bean) == type).findFirst()
        .orElseThrow(() -> new IllegalStateException("Controller bean not found: " + type.getName()));
  }
}
