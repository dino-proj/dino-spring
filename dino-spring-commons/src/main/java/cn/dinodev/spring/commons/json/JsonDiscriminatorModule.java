// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0
package cn.dinodev.spring.commons.json;

import java.lang.annotation.Annotation;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonTypeInfo;

import tools.jackson.core.Version;
import tools.jackson.databind.AnnotationIntrospector;
import tools.jackson.databind.annotation.JsonTypeIdResolver;
import tools.jackson.databind.cfg.MapperConfig;
import tools.jackson.databind.introspect.Annotated;
import tools.jackson.databind.module.SimpleModule;

import cn.dinodev.spring.commons.json.annotation.JsonDiscriminator;

/**
 * 实现对JsonDiscriminator注解的支持模块
 * @author Cody Lu
 * @since 2022-04-23
 */

public class JsonDiscriminatorModule extends SimpleModule {

  @Override
  public void setupModule(SetupContext context) {
    super.setupModule(context);
    context.insertAnnotationIntrospector(new JsonDiscriminatorAnnotationIntrospector());
  }

  /**
   * 处理JsonDiscriminator注解的自定义注解内省器。
   * 该内省器提供基于JsonDiscriminator注解的类型判别支持，
   * 在Jackson中启用多态序列化和反序列化功能。
   */
  public static class JsonDiscriminatorAnnotationIntrospector extends AnnotationIntrospector {

    private static final long serialVersionUID = 1L;

    private static final Version MODULE_VERSION = new Version(4, 0, 0, null, "cn.dinodev.spring", "dino-spring-commons");

    @Override
    public Version version() {
      return MODULE_VERSION;
    }

    @Override
    public boolean isAnnotationBundle(Annotation ann) {
      return ann.annotationType().equals(JsonDiscriminator.class);
    }

    @Override
    public JsonTypeInfo.Value findPolymorphicTypeInfo(MapperConfig<?> config, Annotated ann) {
      var jd = _findAnnotation(ann, JsonDiscriminator.class);
      if (Objects.isNull(jd)) {
        return null;
      }
      JsonTypeInfo info = JsonDiscriminator.class.getAnnotation(JsonTypeInfo.class);
      var value = JsonTypeInfo.Value.from(info).withPropertyName(jd.property());
      if (value.getInclusionType() == JsonTypeInfo.As.EXTERNAL_PROPERTY) {
        value = value.withInclusionType(JsonTypeInfo.As.PROPERTY);
      }
      return value;
    }

    @Override
    public Object findTypeIdResolver(MapperConfig<?> config, Annotated ann) {
      if (Objects.isNull(_findAnnotation(ann, JsonDiscriminator.class))) {
        return null;
      }
      return JsonDiscriminator.class.getAnnotation(JsonTypeIdResolver.class).value();
    }
  }
}
