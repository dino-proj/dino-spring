// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import cn.dinodev.spring.commons.response.Status;

@DisplayName("业务异常")
class BusinessExceptionTest {

  @Test
  @DisplayName("日志中包含编码与错误信息，不包含附加数据")
  void toStringKeepsMessageWithoutData() {
    var error = BusinessException.of(Status.CODE.FAIL_EXISTS.withMsg("您已拥有该会员"), Map.of("mobile", "13800000000"));
    assertThat(error.toString()).contains("code=" + error.getCode()).contains("您已拥有该会员")
        .doesNotContain("13800000000");
  }
}
