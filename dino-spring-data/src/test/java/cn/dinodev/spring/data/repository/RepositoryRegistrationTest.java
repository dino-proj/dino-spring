// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;

import cn.dinodev.spring.data.ambiguous.AmbiguousEntities;
import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;
import cn.dinodev.spring.data.fixture.Repositories.AccountRepository;
import cn.dinodev.spring.data.fixture.Repositories.BadRepository;
import cn.dinodev.spring.data.fixture.Repositories.NoteRepository;
import cn.dinodev.spring.data.fixture.TestDataConfig;
import cn.dinodev.spring.data.split.entity.SplitEntity;
import cn.dinodev.spring.data.split.repository.SplitRepositories;

@DisplayName("仓库扫描注册")
class RepositoryRegistrationTest {

  /**
   * 重复声明同一扫描范围。
   */
  @Configuration
  @EnableDinoDataJdbc(basePackageClasses = TestDataConfig.class)
  static class DuplicateScan {
  }

  @Test
  @DisplayName("扫描注册仓库代理，跳过 @NoRepositoryBean，重复扫描幂等")
  void registers() {
    try (var ctx = new AnnotationConfigApplicationContext(TestDataConfig.class, DuplicateScan.class)) {
      final NoteRepository notes = ctx.getBean(NoteRepository.class);
      assertEquals(1, ctx.getBeanNamesForType(NoteRepository.class).length);
      assertTrue(ctx.getBean(AccountRepository.class).count() >= 0);
      assertEquals(NoteRepository.class, notes.getClass().getInterfaces()[0]);
      assertFalse(ctx.getBeanProvider(BadRepository.class).iterator().hasNext());
    }
  }

  @Test
  @DisplayName("Bean 名冲突时报错，不静默覆盖")
  void nameConflict() {
    final var ctx = new AnnotationConfigApplicationContext();
    ctx.registerBean("repositories.NoteRepository", String.class, () -> "occupied");
    ctx.register(TestDataConfig.class);
    final var error = assertThrows(IllegalStateException.class, ctx::refresh);
    assertTrue(error.getMessage().contains("conflicts"));
    ctx.close();
  }

  /**
   * 扫描到两个候选实体。
   */
  @Configuration
  @EnableDinoDataJdbc(basePackageClasses = AmbiguousEntities.class)
  static class AmbiguousScan {
  }

  @Test
  @DisplayName("以实体基类声明的仓库找到多个实体时启动失败")
  void ambiguousEntity() {
    final var error = assertThrows(IllegalStateException.class,
        () -> new AnnotationConfigApplicationContext(AmbiguousScan.class));
    assertTrue(error.getMessage().contains("Multiple entities"), error.getMessage());
  }

  /**
   * 只扫描到仓库。
   */
  @Configuration
  @EnableDinoDataJdbc(basePackageClasses = SplitRepositories.class)
  static class RepositoryScan {
  }

  /**
   * 只扫描到实体。
   */
  @Configuration
  @EnableDinoDataJdbc(basePackageClasses = SplitEntity.class)
  static class EntityScan {
  }

  @Test
  @DisplayName("仓库与实体由不同的注解扫描到时也能绑定，与注解顺序无关；没有实体时使用才报错")
  void bindAcrossAnnotations() {
    for (var order : new Class<?>[][] { { RepositoryScan.class, EntityScan.class }, { EntityScan.class, RepositoryScan.class } }) {
      try (var ctx = new AnnotationConfigApplicationContext()) {
        ctx.register(TestDataConfig.class);
        ctx.register(order);
        ctx.refresh();
        assertEquals(SplitEntity.class, ctx.getBean(SplitRepositories.SplitRepository.class).entityClass());
      }
    }
    try (var ctx = new AnnotationConfigApplicationContext(TestDataConfig.class, RepositoryScan.class)) {
      final var unbound = ctx.getBean(SplitRepositories.SplitRepository.class);
      assertThrows(IllegalStateException.class, unbound::count);
    }
  }
}
