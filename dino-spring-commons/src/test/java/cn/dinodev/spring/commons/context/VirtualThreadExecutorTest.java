// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.TaskDecorator;

import cn.dinodev.spring.commons.sys.Tenant;

@DisplayName("虚拟线程执行器")
class VirtualThreadExecutorTest {

  @AfterEach
  void clear() {
    DinoContextThreadLocalImpl.remove();
  }

  @Test
  @DisplayName("spring.threads.virtual.enabled=true 时 applicationTaskExecutor 使用虚拟线程并传播上下文")
  void virtualExecutorPropagatesContext() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration.class))
        .withPropertyValues("spring.threads.virtual.enabled=true")
        .withBean(TaskDecorator.class, () -> ContextPropagation::wrap)
        .run(ctx -> {
          final var executor = ctx.getBean("applicationTaskExecutor", AsyncTaskExecutor.class);
          final Tenant tenant = Mockito.mock(Tenant.class);
          Mockito.when(tenant.getId()).thenReturn("vt");
          DinoContextThreadLocalImpl.setCurrentTenant(tenant);

          final CompletableFuture<String> result = executor.submitCompletable(
              () -> Thread.currentThread().isVirtual() + ":" + DinoContextThreadLocalImpl.getCurrentTenant().getId());
          assertThat(result.get()).isEqualTo("true:vt");
        });
  }
}
