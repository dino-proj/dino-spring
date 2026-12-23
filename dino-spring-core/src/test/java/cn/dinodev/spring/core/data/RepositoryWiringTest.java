// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.data;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.ResolvableType;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

import tools.jackson.databind.json.JsonMapper;

import cn.dinodev.spring.core.it.TenantEntities;
import cn.dinodev.spring.data.jdbc.JsonParameterMode;
import cn.dinodev.spring.data.jdbc.ValueCodec;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import cn.dinodev.spring.data.repository.support.RepositoryContext;
import cn.dinodev.spring.data.repository.support.RepositoryProxies;
import cn.dinodev.spring.data.scope.TenantNaming;
import cn.dinodev.sql.dialect.PostgreSQLDialect;
import cn.dinodev.sql.naming.NamingConversion;
import jakarta.persistence.Table;

@DisplayName("core 仓库与实体映射")
class RepositoryWiringTest {

  private static final String BASE_PACKAGE = "cn.dinodev.spring.core";

  @Test
  @DisplayName("所有仓库接口都能创建代理（没有遗留的抽象查询方法）")
  @SuppressWarnings({ "unchecked", "rawtypes" })
  void repositoriesProxy() {
    final RepositoryContext ctx = new RepositoryContext(null, new PostgreSQLDialect(16, NamingConversion.ofSnake()),
        new ValueCodec(new JsonMapper(), new DefaultConversionService(), JsonParameterMode.STRING),
        TenantNaming.defaults());
    final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(
        false) {
      @Override
      protected boolean isCandidateComponent(
          final org.springframework.beans.factory.annotation.AnnotatedBeanDefinition definition) {
        return definition.getMetadata().isInterface();
      }
    };
    scanner.addIncludeFilter(new AssignableTypeFilter(DinoRepository.class));
    final List<String> names = new ArrayList<>();
    for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
      final Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), getClass().getClassLoader());
      if (type.isAnnotationPresent(NoRepositoryBean.class)) {
        continue;
      }
      final var repository = RepositoryProxies.create((Class) type, concreteEntity(type), ctx);
      assertTrue(RepositoryProxies.isBound(repository), type.getName());
      names.add(type.getSimpleName());
    }
    assertTrue(names.size() >= 15, "found repositories: " + names);
  }

  /** 仓库以实体基类声明时，取测试包中多租户应用的实体定义。 */
  private static Class<?> concreteEntity(final Class<?> repository) {
    final Class<?> declared = ResolvableType.forClass(repository).as(DinoRepository.class).getGeneric(0).resolve();
    return java.util.Arrays.stream(TenantEntities.class.getDeclaredClasses()).filter(declared::isAssignableFrom)
        .findFirst().orElse(null);
  }

  @Test
  @DisplayName("所有实体都能解析映射元数据")
  void entityMeta() {
    final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(
        false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(Table.class));
    final List<String> names = new ArrayList<>();
    for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
      final Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), getClass().getClassLoader());
      final EntityMeta meta = EntityMeta.of(type);
      assertNotNull(meta.requireIdColumn(), type.getName());
      assertFalse(meta.getColumns().isEmpty(), type.getName());
      names.add(meta.getTableName());
    }
    assertTrue(names.size() >= 15, "found entities: " + names);
  }
}
