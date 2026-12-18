// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

/**
 * 访问租户数据时当前作用域没有租户。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public class MissingTenantException extends IllegalStateException {

  private static final long serialVersionUID = 1L;

  /**
   * @param message 错误信息
   */
  public MissingTenantException(final String message) {
    super(message);
  }
}
