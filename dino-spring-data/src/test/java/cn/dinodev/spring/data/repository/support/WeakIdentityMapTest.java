// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("弱引用身份 Map")
class WeakIdentityMapTest {

  @Test
  @DisplayName("按对象身份比较，相等但不同的对象互不影响")
  void identity() {
    final WeakIdentityMap<String, Integer> map = new WeakIdentityMap<>();
    final String first = new String("k");
    final String second = new String("k");
    map.put(first, 1);
    assertEquals(1, map.get(first));
    assertNull(map.get(second));
  }

  @Test
  @DisplayName("键被回收后条目被清理")
  void expunge() throws InterruptedException {
    final WeakIdentityMap<Object, Integer> map = new WeakIdentityMap<>();
    for (int i = 0; i < 1000; i++) {
      map.put(new Object(), i);
    }
    for (int i = 0; i < 50 && map.size() > 0; i++) {
      System.gc();
      Thread.sleep(20);
    }
    assertEquals(0, map.size());
  }

  @Test
  @DisplayName("并发写入与读取")
  void concurrent() throws InterruptedException {
    final WeakIdentityMap<Object, Integer> map = new WeakIdentityMap<>();
    final List<Object> keys = new ArrayList<>();
    for (int i = 0; i < 2000; i++) {
      keys.add(new Object());
    }
    final var pool = Executors.newFixedThreadPool(8);
    for (int t = 0; t < 8; t++) {
      final int offset = t;
      pool.execute(() -> {
        for (int i = offset; i < keys.size(); i += 8) {
          map.put(keys.get(i), i);
        }
      });
    }
    pool.shutdown();
    assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
    for (int i = 0; i < keys.size(); i++) {
      assertEquals(i, map.get(keys.get(i)));
    }
  }
}
