// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import cn.dinodev.spring.commons.sys.Tenant;

@DisplayName("线程上下文传播")
class ContextPropagationTest {

  private static Tenant tenant(final String id) {
    final Tenant tenant = Mockito.mock(Tenant.class);
    Mockito.when(tenant.getId()).thenReturn(id);
    return tenant;
  }

  @AfterEach
  void clear() {
    DinoContextThreadLocalImpl.remove();
  }

  @Test
  @DisplayName("新线程不再继承创建者的租户")
  void notInherited() throws InterruptedException {
    DinoContextThreadLocalImpl.setCurrentTenant(tenant("ta"));
    final AtomicReference<Tenant> seen = new AtomicReference<>(tenant("unset"));
    final Thread thread = new Thread(() -> seen.set(DinoContextThreadLocalImpl.getCurrentTenant()));
    thread.start();
    thread.join();
    assertNull(seen.get());
    final Thread virtual = Thread.ofVirtual().start(() -> seen.set(DinoContextThreadLocalImpl.getCurrentTenant()));
    virtual.join();
    assertNull(seen.get());
  }

  @Test
  @DisplayName("wrap 把上下文带到线程池与虚拟线程，结束后线程池线程不残留")
  void wrapPropagates() throws Exception {
    final var pool = Executors.newSingleThreadExecutor();
    try {
      DinoContextThreadLocalImpl.setCurrentTenant(tenant("ta"));
      assertEquals("ta", pool.submit(ContextPropagation.wrap(
          () -> DinoContextThreadLocalImpl.getCurrentTenant().getId())).get());
      DinoContextThreadLocalImpl.remove();
      assertNull(pool.submit(() -> DinoContextThreadLocalImpl.getCurrentTenant()).get(), "no leak in pool thread");
      DinoContextThreadLocalImpl.setCurrentTenant(tenant("tb"));
      try (var vt = Executors.newVirtualThreadPerTaskExecutor()) {
        assertEquals("tb", vt.submit(ContextPropagation.wrap(
            () -> DinoContextThreadLocalImpl.getCurrentTenant().getId())).get());
      }
    } finally {
      pool.shutdown();
    }
  }

  @Test
  @DisplayName("在调用者线程执行（CallerRunsPolicy）时还原而不是清空调用者上下文")
  void restoresCallerContext() {
    DinoContextThreadLocalImpl.setCurrentTenant(tenant("caller"));
    final Runnable wrapped;
    {
      DinoContextThreadLocalImpl.setCurrentTenant(tenant("task"));
      wrapped = ContextPropagation.wrap(() -> assertEquals("task", DinoContextThreadLocalImpl.getCurrentTenant().getId()));
      DinoContextThreadLocalImpl.setCurrentTenant(tenant("caller"));
    }
    wrapped.run();
    assertEquals("caller", DinoContextThreadLocalImpl.getCurrentTenant().getId());
  }
}
