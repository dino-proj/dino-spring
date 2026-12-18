// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.autoconfig;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import tools.jackson.databind.json.JsonMapper;

@DisplayName("框架 JsonMapper 约定")
class DinoJsonMapperTest {

  public static class Sample {
    public Date createAt = new Date(1_734_500_000_000L);
    public int count;
  }

  private final JsonMapper mapper = new DinoDataAutoConfiguration()
      .jsonMapper(new DefaultListableBeanFactory().getBeanProvider(JsonMapper.Builder.class));

  @Test
  @DisplayName("Date 输出毫秒时间戳、属性 snake_case")
  void writesDatesAsTimestampsInSnakeCase() {
    assertThat(mapper.writeValueAsString(new Sample())).contains("\"create_at\":1734500000000");
  }

  @Test
  @DisplayName("忽略未知属性，基本类型接受 null")
  void lenientDeserialization() {
    var sample = mapper.convertValue(Map.of("unknown", 1), Sample.class);
    assertThat(sample.count).isZero();
    assertThat(mapper.readValue("{\"count\":null,\"x\":1}", Sample.class).count).isZero();
  }
}
