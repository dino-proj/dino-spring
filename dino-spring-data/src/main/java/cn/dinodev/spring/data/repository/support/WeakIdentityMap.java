// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository.support;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 无锁的弱引用键、按对象身份比较的并发 Map（内部使用）。键被 GC 回收后，条目在后续写入时清理。
 *
 * @param <K> 键类型
 * @param <V> 值类型
 */
final class WeakIdentityMap<K, V> {

  private final Map<Key<K>, V> map = new ConcurrentHashMap<>();
  private final ReferenceQueue<K> queue = new ReferenceQueue<>();

  void put(final K key, final V value) {
    expunge();
    map.put(new Key<>(key, queue), value);
  }

  V get(final K key) {
    return map.get(new Key<>(key, null));
  }

  int size() {
    expunge();
    return map.size();
  }

  private void expunge() {
    for (Reference<? extends K> ref = queue.poll(); ref != null; ref = queue.poll()) {
      map.remove(ref);
    }
  }

  /**
   * 按身份比较的弱引用键；查询时用临时键（不入队）。
   */
  private static final class Key<K> extends WeakReference<K> {

    private final int hash;

    Key(final K referent, final ReferenceQueue<K> queue) {
      super(referent, queue);
      this.hash = System.identityHashCode(referent);
    }

    @Override
    public int hashCode() {
      return hash;
    }

    @Override
    public boolean equals(final Object other) {
      if (this == other) {
        return true;
      }
      if (!(other instanceof Key<?> key)) {
        return false;
      }
      final Object mine = get();
      return mine != null && mine == key.get();
    }
  }
}
