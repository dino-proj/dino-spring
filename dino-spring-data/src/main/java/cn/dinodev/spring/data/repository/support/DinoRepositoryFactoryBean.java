// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.InitializingBean;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * 仓库接口的 FactoryBean。
 *
 * @param <R> 仓库接口类型
 * @author Cody Lu
 * @since 2026-12-17
 */
public class DinoRepositoryFactoryBean<R extends DinoRepository<?, ?>> implements FactoryBean<R>, BeanFactoryAware,
    InitializingBean {

  private final Class<R> repositoryInterface;
  private BeanFactory beanFactory;
  private R repository;

  /**
   * @param repositoryInterface 仓库接口
   */
  public DinoRepositoryFactoryBean(final Class<R> repositoryInterface) {
    this.repositoryInterface = repositoryInterface;
  }

  @Override
  public void setBeanFactory(final BeanFactory beanFactory) {
    this.beanFactory = beanFactory;
  }

  @Override
  public void afterPropertiesSet() {
    repository = RepositoryProxies.create(repositoryInterface, beanFactory.getBean(RepositoryContext.class));
  }

  @Override
  public R getObject() {
    return repository;
  }

  @Override
  public Class<?> getObjectType() {
    return repositoryInterface;
  }
}
