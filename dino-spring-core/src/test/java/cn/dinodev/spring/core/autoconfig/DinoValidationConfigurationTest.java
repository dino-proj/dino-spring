// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.autoconfig;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import cn.dinodev.spring.commons.request.PostBody;
import jakarta.validation.constraints.NotBlank;

@DisplayName("校验与框架默认配置")
class DinoValidationConfigurationTest {

  public static class Req {
    @NotBlank
    public String name;
  }

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
      .withUserConfiguration(DinoValidationConfiguration.class);

  @Test
  @DisplayName("PostBody 仍级联校验 body（含集合），不使用 JPA 可达性判断，MVC 复用 Boot 校验器")
  void cascadesWithoutJpa() {
    runner.run(ctx -> {
      var validator = ctx.getBean("defaultValidator", LocalValidatorFactoryBean.class);
      assertThat(validator.getTraversableResolver())
          .isInstanceOf(DinoValidationConfiguration.TraverseAllResolver.class);

      var single = new PostBody<Req>();
      single.setBody(new Req());
      assertThat(validator.validate(single)).extracting(v -> v.getPropertyPath().toString())
          .containsExactly("body.name");

      var list = new PostBody<List<Req>>();
      list.setBody(List.of(new Req()));
      assertThat(validator.validate(list)).extracting(v -> v.getPropertyPath().toString())
          .containsExactly("body[0].name");

      var mvc = new WebMvcConfig();
      mvc.setApplicationContext(ctx);
      assertThat(mvc.getValidator()).isSameAs(validator);
    });
  }

  @Test
  @DisplayName("框架默认配置优先级最低，可被应用配置覆盖")
  void defaultsAreOverridable() {
    var key = "logging.level.org.hibernate.validator.internal.metadata.aggregated.CascadingMetaDataBuilder";
    var env = new MockEnvironment();
    new DinoDefaultPropertiesEnvironmentPostProcessor().postProcessEnvironment(env, null);
    assertThat(env.getProperty(key)).isEqualTo("ERROR");

    var overridden = new MockEnvironment().withProperty(key, "WARN");
    new DinoDefaultPropertiesEnvironmentPostProcessor().postProcessEnvironment(overridden, null);
    assertThat(overridden.getProperty(key)).isEqualTo("WARN");
  }
}
