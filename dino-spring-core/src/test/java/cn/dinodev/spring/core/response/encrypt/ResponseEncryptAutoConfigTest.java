// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.response.encrypt;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

@DisplayName("响应加密默认关闭")
class ResponseEncryptAutoConfigTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(ResponseEncryptAutoConfig.class);

  @Test
  @DisplayName("未配置时不创建加密器，也不要求 aesKey")
  void disabledByDefault() {
    runner.run(ctx -> {
      assertThat(ctx).hasNotFailed();
      assertThat(ctx).doesNotHaveBean(ResponseDataEncryptor.class);
    });
  }

  @Test
  @DisplayName("显式开启后必须配置合法的 aesKey")
  void enabledRequiresKey() {
    runner.withPropertyValues("dino.spring.response.encrypt.enabled=true")
        .run(ctx -> assertThat(ctx).hasFailed());
    runner.withPropertyValues("dino.spring.response.encrypt.enabled=true",
        "dino.spring.response.encrypt.aes-key=0123456789abcdef")
        .run(ctx -> assertThat(ctx).hasSingleBean(ResponseDataEncryptor.class));
  }
}
