// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.commons.context;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 线程上下文的显式传播。各模块注册自己的 {@link Propagator}（用户 / 租户上下文、认证会话、数据作用域等），
 * {@link #wrap(Runnable)} 在提交任务的线程捕获全部上下文，在执行线程恢复，执行结束后还原执行线程原有的上下文
 * （而不是清空，以兼容 {@code CallerRunsPolicy} 在调用者线程上执行的情况）。
 * <p>
 * 框架已注册 {@code TaskDecorator}，Spring 管理的线程池（含虚拟线程执行器）会自动传播；自建线程池需自行包装任务。
 *
 * @author Cody Lu
 * @since 2026-12-18
 */
public final class ContextPropagation {

  private static final List<Propagator> PROPAGATORS = new CopyOnWriteArrayList<>();

  /**
   * 单个上下文的捕获与恢复。
   */
  public interface Propagator {

    /**
     * 在当前线程捕获上下文。
     *
     * @return 快照，可为 null
     */
    Object capture();

    /**
     * 在当前线程恢复上下文（快照为 null 表示清空）。
     *
     * @param snapshot {@link #capture()} 的结果
     */
    void restore(Object snapshot);
  }

  private ContextPropagation() {
  }

  /**
   * 注册传播器（重复注册同一实例会被忽略）。
   *
   * @param propagator 传播器
   */
  public static void register(final Propagator propagator) {
    // 各上下文在类初始化时各注册一次，contains + add 的竞争最多造成重复捕获，不影响正确性
    if (!PROPAGATORS.contains(propagator)) {
      PROPAGATORS.add(propagator);
    }
  }

  private static Object[] captureAll(final List<Propagator> list) {
    final Object[] snapshots = new Object[list.size()];
    for (int i = 0; i < snapshots.length; i++) {
      snapshots[i] = list.get(i).capture();
    }
    return snapshots;
  }

  private static void restoreAll(final List<Propagator> list, final Object[] snapshots) {
    for (int i = 0; i < snapshots.length; i++) {
      list.get(i).restore(snapshots[i]);
    }
  }

  /**
   * 捕获当前线程的全部上下文，在执行任务的线程中恢复。
   *
   * @param task 任务
   * @return 包装后的任务
   */
  public static Runnable wrap(final Runnable task) {
    final List<Propagator> list = List.copyOf(PROPAGATORS);
    final Object[] captured = captureAll(list);
    return () -> {
      final Object[] previous = captureAll(list);
      restoreAll(list, captured);
      try {
        task.run();
      } finally {
        restoreAll(list, previous);
      }
    };
  }

  /**
   * 捕获当前线程的全部上下文，在执行任务的线程中恢复。
   *
   * @param <T> 返回类型
   * @param task 任务
   * @return 包装后的任务
   */
  public static <T> Callable<T> wrap(final Callable<T> task) {
    final List<Propagator> list = List.copyOf(PROPAGATORS);
    final Object[] captured = captureAll(list);
    return () -> {
      final Object[] previous = captureAll(list);
      restoreAll(list, captured);
      try {
        return task.call();
      } finally {
        restoreAll(list, previous);
      }
    };
  }
}
