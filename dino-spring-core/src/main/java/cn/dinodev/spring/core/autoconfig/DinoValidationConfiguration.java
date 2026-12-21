// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import java.lang.annotation.ElementType;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.validation.autoconfigure.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.validation.Path;
import jakarta.validation.TraversableResolver;

/**
 * Bean Validation 配置。
 *
 * <p>框架不使用 JPA（实体只借用 {@code jakarta.persistence} 注解），而 Hibernate Validator 发现类路径上有
 * {@code jakarta.persistence-api} 时会查找 JPA 实现来判断懒加载属性，并告警 "No valid providers found"。
 * 这里改用始终可达的 {@link TraversableResolver}，与没有 JPA 实现时的行为一致。</p>
 *
 * @author Cody Lu
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(ValidationConfigurationCustomizer.class)
public class DinoValidationConfiguration {

  @Bean
  ValidationConfigurationCustomizer dinoTraversableResolverCustomizer() {
    return configuration -> configuration.traversableResolver(new TraverseAllResolver());
  }

  /**
   * 所有属性均可达、可级联的解析器。
   */
  static class TraverseAllResolver implements TraversableResolver {

    @Override
    public boolean isReachable(Object traversableObject, Path.Node traversableProperty, Class<?> rootBeanType,
        Path pathToTraversableObject, ElementType elementType) {
      return true;
    }

    @Override
    public boolean isCascadable(Object traversableObject, Path.Node traversableProperty, Class<?> rootBeanType,
        Path pathToTraversableObject, ElementType elementType) {
      return true;
    }
  }
}
