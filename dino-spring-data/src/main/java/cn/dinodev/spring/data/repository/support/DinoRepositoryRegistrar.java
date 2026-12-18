// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.beans.Introspector;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.BeanClassLoaderAware;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.ResourceLoaderAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;

/**
 * 扫描 {@link DinoRepository} 子接口并注册为 Bean（跳过 {@link NoRepositoryBean}）。
 * <p>
 * 默认扫描注解所在类的包；框架自带的仓库位于 {@code cn.dinodev.spring.core}，应用需将其加入扫描范围。
 * Bean 名为接口简单名首字母小写，不同包中同名接口会直接报错，避免静默覆盖。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
public class DinoRepositoryRegistrar
    implements ImportBeanDefinitionRegistrar, ResourceLoaderAware, EnvironmentAware, BeanClassLoaderAware {

  private static final String REPOSITORY_INTERFACE = DinoRepositoryRegistrar.class.getName() + ".interface";

  private ResourceLoader resourceLoader;
  private Environment environment;
  private ClassLoader classLoader;

  @Override
  public void setResourceLoader(final ResourceLoader resourceLoader) {
    this.resourceLoader = resourceLoader;
  }

  @Override
  public void setEnvironment(final Environment environment) {
    this.environment = environment;
  }

  @Override
  public void setBeanClassLoader(final ClassLoader classLoader) {
    this.classLoader = classLoader;
  }

  @Override
  public void registerBeanDefinitions(final AnnotationMetadata metadata, final BeanDefinitionRegistry registry) {
    final Map<String, Object> attrs = metadata.getAnnotationAttributes(EnableDinoDataJdbc.class.getName());
    final Set<String> packages = new LinkedHashSet<>();
    if (attrs != null) {
      addAll(packages, (String[]) attrs.get("value"));
      addAll(packages, (String[]) attrs.get("basePackages"));
      for (Class<?> c : (Class<?>[]) attrs.get("basePackageClasses")) {
        packages.add(ClassUtils.getPackageName(c));
      }
    }
    if (packages.isEmpty()) {
      packages.add(ClassUtils.getPackageName(metadata.getClassName()));
    }
    final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(
        false, environment) {
      @Override
      protected boolean isCandidateComponent(final AnnotatedBeanDefinition beanDefinition) {
        final var md = beanDefinition.getMetadata();
        return md.isInterface() && md.isIndependent() && !md.hasAnnotation(NoRepositoryBean.class.getName())
            && !DinoRepository.class.getName().equals(md.getClassName());
      }
    };
    scanner.addIncludeFilter(new AssignableTypeFilter(DinoRepository.class));
    if (resourceLoader != null) {
      scanner.setResourceLoader(resourceLoader);
    }
    for (String pkg : packages) {
      for (BeanDefinition candidate : scanner.findCandidateComponents(pkg)) {
        final String className = candidate.getBeanClassName();
        final String beanName = Introspector.decapitalize(ClassUtils.getShortName(className));
        if (registry.containsBeanDefinition(beanName)) {
          final Object existing = registry.getBeanDefinition(beanName).getAttribute(REPOSITORY_INTERFACE);
          if (className.equals(existing)) {
            continue;
          }
          throw new IllegalStateException("Repository bean name '" + beanName + "' for " + className
              + " conflicts with an existing bean (" + (existing != null ? existing
                  : registry.getBeanDefinition(beanName).getBeanClassName())
              + "); rename one of the interfaces");
        }
        final Class<?> type = ClassUtils.resolveClassName(className,
            classLoader != null ? classLoader : ClassUtils.getDefaultClassLoader());
        final var definition = BeanDefinitionBuilder.genericBeanDefinition(DinoRepositoryFactoryBean.class)
            .addConstructorArgValue(type).getBeanDefinition();
        definition.setAttribute(org.springframework.beans.factory.FactoryBean.OBJECT_TYPE_ATTRIBUTE, type);
        definition.setAttribute(REPOSITORY_INTERFACE, className);
        registry.registerBeanDefinition(beanName, definition);
      }
    }
  }

  private static void addAll(final Set<String> set, final String[] values) {
    if (values != null) {
      for (String v : values) {
        if (!v.isBlank()) {
          set.add(v);
        }
      }
    }
  }
}
