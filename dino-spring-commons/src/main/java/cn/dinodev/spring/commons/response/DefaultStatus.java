// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.response;

import jakarta.annotation.Nonnull;
import lombok.RequiredArgsConstructor;

/**
 * 默认的Status实现
 */
@RequiredArgsConstructor
class DefaultStatus implements Status {

  private final int code;
  private final String msg;

  @Override
  public int getCode() {
    return this.code;
  }

  @Override
  public String getMsg() {
    return this.msg;
  }

  @Override
  public Status withMsg(@Nonnull String msg) {
    return Status.fail(this.code, msg);
  }

  @Override
  public Status withMsg(@Nonnull String msg, Object... args) {
    return Status.fail(this.code, msg, args);
  }

}
