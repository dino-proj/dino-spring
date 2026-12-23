// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.controller;

import java.io.Serializable;
import java.lang.reflect.Modifier;

import jakarta.annotation.Nonnull;

import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.core.service.ServiceBase;
import cn.dinodev.spring.core.service.ServiceBeanResolver;
import cn.dinodev.spring.core.vo.VoBase;
import cn.dinodev.spring.data.domain.EntityBase;

/**
 *
 * @author Cody Lu
 */

public interface ControllerBase<S extends ServiceBase<E, K>, E extends EntityBase<K>, VO extends VoBase<K>, K extends Serializable>
    extends ServiceBeanResolver<S> {

  /**
   * Vo类的Class
   * @return
   */
  @Nonnull
  default Class<VO> voClass() {
    return TypeUtils.getGenericParamClass(this, CrudControllerBase.class, 2);
  }

  /**
   * Entity类的Class
   * @return
   */
  @Nonnull
  default Class<E> entityClass() {
    Class<E> declared = TypeUtils.getGenericParamClass(this, CrudControllerBase.class, 1);
    // 框架自带的服务以实体基类声明，取应用实际定义的实体
    return declared == null || Modifier.isAbstract(declared.getModifiers()) ? service().getEntityClass() : declared;
  }

}
