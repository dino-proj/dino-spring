// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 框架默认配置，优先级最低，应用配置可以覆盖。
 *
 * <ul>
 *   <li>{@code PostBody<T>} 的 {@code @Valid T body} 需要在运行时级联校验集合（如 {@code PostBody<List<X>>}），
 *       Hibernate Validator 9 对这种"可能是容器"的声明每个类型告警一次 HV000272。行为是预期的，
 *       因此把该日志类别默认调到 ERROR。</li>
 * </ul>
 *
 * @author Cody Lu
 */
public class DinoDefaultPropertiesEnvironmentPostProcessor implements EnvironmentPostProcessor {

  /** 属性源名称 */
  public static final String PROPERTY_SOURCE_NAME = "dinoDefaultProperties";

  private static final Map<String, Object> DEFAULTS = Map.of(
      "logging.level.org.hibernate.validator.internal.metadata.aggregated.CascadingMetaDataBuilder", "ERROR");

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
    if (!environment.getPropertySources().contains(PROPERTY_SOURCE_NAME)) {
      environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, DEFAULTS));
    }
  }
}
