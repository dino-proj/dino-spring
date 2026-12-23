// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import java.io.IOException;

import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.fasterxml.jackson.annotation.JsonTypeName;

import cn.dinodev.spring.commons.json.AnnotionedJsonTypeIdResolver;
import cn.dinodev.spring.core.modules.framework.annotion.PageTemplate;
import cn.dinodev.spring.core.security.DinoAuthAutoConfig;
import cn.dinodev.spring.data.autoconfig.DinoDataAutoConfiguration;
import jakarta.annotation.PostConstruct;

/**
 *
 * @author Cody Lu
 */

@Configuration
@ImportAutoConfiguration({ DinoDataAutoConfiguration.class, DinoAuthAutoConfig.class })
@AutoConfigureAfter(DinoDataAutoConfiguration.class)
@AutoConfigureBefore(DinoAuthAutoConfig.class)
public class DinoCoreAutoConfiguration {

  final Environment environment;

  DinoCoreAutoConfiguration(Environment environment) {
    this.environment = environment;
  }

  /**
   * 初始化方法，配置JSON类型解析器
   * @throws IOException IO异常
   */
  @PostConstruct
  public void init() throws IOException {
    //添加Json的继承多态支持器
    AnnotionedJsonTypeIdResolver.addAnnotion(JsonTypeName.class, JsonTypeName::value, "cn.dinodev.spring");
    AnnotionedJsonTypeIdResolver.addAnnotion(PageTemplate.class, PageTemplate::name, "cn.dinodev.spring");
  }

}
