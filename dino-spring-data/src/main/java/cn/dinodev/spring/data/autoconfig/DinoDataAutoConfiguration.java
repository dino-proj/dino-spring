// Copyright 2023 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.autoconfig;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.util.Assert;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import cn.dinodev.spring.commons.autoconfig.DinoCommonsAutoConfiguration;
import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.commons.json.JsonDiscriminatorModule;
import cn.dinodev.spring.data.meta.ConvertibleTypes;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author Cody Lu
 */

@Slf4j
@Configuration
@ImportAutoConfiguration(DinoCommonsAutoConfiguration.class)
@AutoConfigureAfter(DinoCommonsAutoConfiguration.class)
public class DinoDataAutoConfiguration {

  @Autowired
  private ContextHelper contextHelper;

  /**
   * 检查必要的依赖项是否正确初始化
   *
   * <p>在配置初始化完成后验证 {@link ContextHelper} 是否已正确注入，
   * 确保DinoData模块的依赖项按正确的顺序初始化。</p>
   *
   * @throws IllegalArgumentException 如果contextHelper为null
   */
  @PostConstruct
  public void check() {
    Assert.notNull(this.contextHelper, "contextHelper should init before DinoDataAutoConfiguration");
  }

  /**
   * 框架统一的 Jackson 3 {@link JsonMapper}（API 响应与 JSON 列共用）。
   *
   * <p>若存在 Spring Boot 的 {@code JsonMapper.Builder}（spring-boot-jackson），在其基础上叠加框架约定，
   * 从而保留 {@code spring.jackson.*} 配置与 {@code JsonMapperBuilderCustomizer}；否则使用默认构建器。</p>
   *
   * @param bootBuilder Spring Boot 提供的构建器（原型 Bean，可能不存在）
   * @return JsonMapper
   */
  @Bean({ "jsonMapper", "objectMapper" })
  @Primary
  @ConditionalOnMissingBean(JsonMapper.class)
  JsonMapper jsonMapper(ObjectProvider<JsonMapper.Builder> bootBuilder) {
    log.info("--->> json: setup jackson JsonMapper");
    var builder = bootBuilder.getIfAvailable(JsonMapper::builder);
    builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    builder.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
    builder.enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY);
    // 保持与 Jackson 2 一致：Date 输出为毫秒时间戳（Jackson 3 默认改为 ISO 字符串）
    builder.enable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS);
    builder.enable(EnumFeature.WRITE_ENUMS_USING_TO_STRING);
    builder.enable(EnumFeature.READ_ENUMS_USING_TO_STRING);
    builder.enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS);
    builder.enable(MapperFeature.DEFAULT_VIEW_INCLUSION);
    builder.propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    builder.addModule(new JsonDiscriminatorModule());
    return builder.build();
  }

  @Bean("dataConversionService")
  ConversionService dataConversionService(ApplicationContext applicationContext) {
    log.info("--->> conversion: setup dataConversionService");
    var dataConversionService = new DefaultConversionService();
    ApplicationConversionService.addApplicationConverters(dataConversionService);

    var genericConverters = applicationContext.getBeansOfType(GenericConverter.class);
    for (var kv : genericConverters.entrySet()) {
      log.info("   -- register GenericConverter {}: {}", kv.getKey(), kv.getValue());
      dataConversionService.addConverter(kv.getValue());
      final var pairs = kv.getValue().getConvertibleTypes();
      if (pairs != null) {
        pairs.stream().filter(p -> p.getTargetType() == String.class)
            .forEach(p -> ConvertibleTypes.register(p.getSourceType()));
      }
    }
    return dataConversionService;
  }

}
