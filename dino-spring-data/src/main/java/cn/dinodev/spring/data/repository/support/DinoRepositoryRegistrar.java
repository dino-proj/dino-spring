// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.beans.Introspector;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.beans.factory.BeanClassLoaderAware;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConstructorArgumentValues;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.ResourceLoaderAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.ResolvableType;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.repository.NoRepositoryBean;
import lombok.extern.slf4j.Slf4j;
import jakarta.persistence.Table;

/**
 * 扫描 {@link DinoRepository} 子接口并注册为 Bean（跳过 {@link NoRepositoryBean}）。
 * <p>
 * 默认扫描注解所在类的包；框架自带的仓库位于 {@code cn.dinodev.spring.core}，应用需将其加入扫描范围。
 * Bean 名为接口简单名首字母小写，不同包中同名接口会直接报错，避免静默覆盖。
 * <p>
 * 仓库以抽象的实体基类声明时（框架自带的仓库），在扫描范围内查找继承该基类且带 {@code @Table} 的实体并绑定：找到多个时启动失败；
 * 没有时仓库仍可注入，但调用会抛异常，应用不使用该模块则无需定义实体。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
@Slf4j
public class DinoRepositoryRegistrar
    implements ImportBeanDefinitionRegistrar, ResourceLoaderAware, EnvironmentAware, BeanClassLoaderAware {

  private static final String REPOSITORY_INTERFACE = DinoRepositoryRegistrar.class.getName() + ".interface";
  private static final String ENTITY_BASE = DinoRepositoryRegistrar.class.getName() + ".entityBase";
  private static final String SCANNED_PACKAGES = DinoRepositoryRegistrar.class.getName() + ".packages";

  private ResourceLoader resourceLoader;
  private Environment environment;
  private ClassLoader classLoader;
  /** 多次扫描之间复用类元数据。 */
  private MetadataReaderFactory metadataReaders = new CachingMetadataReaderFactory();

  @Override
  public void setResourceLoader(final ResourceLoader resourceLoader) {
    this.resourceLoader = resourceLoader;
    this.metadataReaders = new CachingMetadataReaderFactory(resourceLoader);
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
    scanner.setMetadataReaderFactory(metadataReaders);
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
            .addConstructorArgValue(type).addConstructorArgValue(null).getBeanDefinition();
        definition.setAttribute(org.springframework.beans.factory.FactoryBean.OBJECT_TYPE_ATTRIBUTE, type);
        definition.setAttribute(REPOSITORY_INTERFACE, className);
        final Class<?> declared = ResolvableType.forClass(type).as(DinoRepository.class).getGeneric(0).resolve();
        if (declared != null && Modifier.isAbstract(declared.getModifiers())) {
          definition.setAttribute(ENTITY_BASE, declared);
        }
        registry.registerBeanDefinition(beanName, definition);
      }
    }
    bindEntities(registry, scannedPackages(registry, packages));
  }

  /** 累计所有 {@code @EnableDinoDataJdbc} 的扫描包：仓库与实体可以由不同的注解扫描到。 */
  private static Set<String> scannedPackages(final BeanDefinitionRegistry registry, final Set<String> packages) {
    final Set<String> all = new LinkedHashSet<>(packages);
    if (registry.containsBeanDefinition(SCANNED_PACKAGES)) {
      all.addAll(Set.of((String[]) registry.getBeanDefinition(SCANNED_PACKAGES).getAttribute(SCANNED_PACKAGES)));
      registry.removeBeanDefinition(SCANNED_PACKAGES);
    }
    // 仅用于在多次注册之间传递数据，抽象定义不会实例化
    final var marker = BeanDefinitionBuilder.genericBeanDefinition(Object.class).setAbstract(true).getBeanDefinition();
    marker.setAttribute(SCANNED_PACKAGES, all.toArray(String[]::new));
    registry.registerBeanDefinition(SCANNED_PACKAGES, marker);
    return all;
  }

  private void bindEntities(final BeanDefinitionRegistry registry, final Set<String> packages) {
    final EntityBinder binder = new EntityBinder(packages);
    for (String name : registry.getBeanDefinitionNames()) {
      final BeanDefinition definition = registry.getBeanDefinition(name);
      if (definition.getAttribute(ENTITY_BASE) instanceof Class<?> entityBase) {
        definition.getConstructorArgumentValues().addIndexedArgumentValue(1, new ConstructorArgumentValues.ValueHolder(
            binder.bind(entityBase)));
      }
    }
  }

  /** 为以实体基类声明的仓库查找实际的实体。 */
  private final class EntityBinder {

    private final Set<String> packages;
    private final Map<Class<?>, Class<?>> bound = new HashMap<>();

    EntityBinder(final Set<String> packages) {
      this.packages = packages;
    }

    Class<?> bind(final Class<?> entityBase) {
      return bound.computeIfAbsent(entityBase, this::find);
    }

    private Class<?> find(final Class<?> entityBase) {
      final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(
          false, environment);
      scanner.addIncludeFilter(new AssignableTypeFilter(entityBase));
      if (resourceLoader != null) {
        scanner.setResourceLoader(resourceLoader);
      }
      scanner.setMetadataReaderFactory(metadataReaders);
      final Set<String> found = new TreeSet<>();
      for (String pkg : packages) {
        // 继承实体基类的 VO 等没有 @Table，不是实体
        scanner.findCandidateComponents(pkg).stream()
            .filter(c -> ((AnnotatedBeanDefinition) c).getMetadata().hasAnnotation(Table.class.getName()))
            .forEach(c -> found.add(c.getBeanClassName()));
      }
      if (found.size() > 1) {
        throw new IllegalStateException("Multiple entities extend " + entityBase.getName() + ": " + found
            + "; keep exactly one of them concrete");
      }
      if (found.isEmpty()) {
        if (log.isDebugEnabled()) {
          log.debug("no entity extends {}, its repository is not available", entityBase.getName());
        }
        return null;
      }
      final String entity = found.iterator().next();
      if (log.isInfoEnabled()) {
        log.info("bind entity {} to {}", entity, entityBase.getSimpleName());
      }
      return ClassUtils.resolveClassName(entity, classLoader != null ? classLoader : ClassUtils.getDefaultClassLoader());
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
