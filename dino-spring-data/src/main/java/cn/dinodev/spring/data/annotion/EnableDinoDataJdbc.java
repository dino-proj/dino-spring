// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.annotion;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.context.annotation.Import;

import cn.dinodev.spring.data.autoconfig.DinoDataAutoConfiguration;
import cn.dinodev.spring.data.autoconfig.DinoDataJdbcConfiguration;
import cn.dinodev.spring.data.repository.support.DinoRepositoryRegistrar;

/**
 * 启用 Dino 数据层：注册数据访问基础设施，并扫描 {@code DinoRepository} 子接口创建仓库 Bean。
 *
 * @author Cody Lu
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Import({ DinoDataAutoConfiguration.class, DinoDataJdbcConfiguration.class, DinoRepositoryRegistrar.class })
public @interface EnableDinoDataJdbc {

  /**
   * 同 {@link #basePackages()}。
   *
   * @return 扫描包
   */
  String[] value() default {};

  /**
   * 扫描仓库接口的包，默认为注解所在类的包。
   *
   * @return 扫描包
   */
  String[] basePackages() default {};

  /**
   * 以类所在包作为扫描包。
   *
   * @return 类
   */
  Class<?>[] basePackageClasses() default {};
}
