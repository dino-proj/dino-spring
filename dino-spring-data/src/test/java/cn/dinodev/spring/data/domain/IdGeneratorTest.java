// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("UUIDv7 主键生成")
class IdGeneratorTest {

  @Test
  @DisplayName("版本 7、RFC 变体，时间戳为当前毫秒")
  void layout() {
    final long before = System.currentTimeMillis();
    final UUID id = IdGenerator.uuidV7().uuid();
    final long after = System.currentTimeMillis();
    assertEquals(7, id.version());
    assertEquals(2, id.variant());
    final long millis = id.getMostSignificantBits() >>> 16;
    assertTrue(millis >= before && millis <= after + 1, () -> millis + " not in [" + before + ", " + after + "]");
  }

  @Test
  @DisplayName("同一生成器严格递增，字符串按字典序即生成顺序")
  void monotonicAndSortable() {
    final IdGenerator generator = IdGenerator.uuidV7();
    final List<String> ids = new ArrayList<>();
    for (int i = 0; i < 20_000; i++) {
      ids.add(generator.uuid().toString());
    }
    final List<String> sorted = new ArrayList<>(ids);
    sorted.sort(null);
    assertEquals(ids, sorted);
    assertEquals(ids.size(), Set.copyOf(ids).size());
  }

  @Test
  @DisplayName("并发（虚拟线程）生成不重复")
  void concurrentUnique() throws Exception {
    final IdGenerator generator = IdGenerator.uuidV7();
    final Set<UUID> ids = ConcurrentHashMap.newKeySet();
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int t = 0; t < 16; t++) {
        executor.submit(() -> {
          for (int i = 0; i < 5_000; i++) {
            ids.add(generator.uuid());
          }
        });
      }
    }
    assertEquals(80_000, ids.size());
  }
}
