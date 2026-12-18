// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.scope;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import cn.dinodev.spring.commons.context.ContextHelper;
import lombok.extern.slf4j.Slf4j;

/**
 * 数据访问作用域（线程内）。
 * <p>
 * 仓库根据当前作用域自动施加租户隔离：
 * <ul>
 *   <li>默认：租户取自 {@link ContextHelper#currentTenantId()}；没有租户时访问租户实体<b>抛出异常</b>（fail closed）。</li>
 *   <li>{@link #runAsTenant(String, Supplier)}：显式以某租户身份执行（如定时任务、消息消费）。</li>
 *   <li>{@link #runAsSystem(String, Supplier)}：系统身份，行级租户实体不加租户过滤（跨租户读写），插入时保留实体自带的租户（可为 null 表示平台数据），必须给出原因；
 *       表级 / schema 级租户实体仍需要租户。</li>
 * </ul>
 * 作用域可嵌套，退出时自动恢复。跨线程执行时使用 {@link #wrap(Runnable)} / {@link #wrap(Callable)} 传递。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
@Slf4j
public final class DataScope {

  private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

  private DataScope() {
  }

  /**
   * 作用域帧。
   */
  private record Frame(String tenantId, boolean system, String reason) {
  }

  /**
   * 以指定租户身份执行。
   *
   * @param <T> 返回类型
   * @param tenantId 租户 ID
   * @param action 操作
   * @return 操作结果
   */
  public static <T> T runAsTenant(final String tenantId, final Supplier<T> action) {
    if (tenantId == null || tenantId.isBlank()) {
      throw new IllegalArgumentException("tenantId cannot be blank");
    }
    return run(new Frame(tenantId, false, null), action);
  }

  /**
   * 以指定租户身份执行。
   *
   * @param tenantId 租户 ID
   * @param action 操作
   */
  public static void runAsTenant(final String tenantId, final Runnable action) {
    runAsTenant(tenantId, () -> {
      action.run();
      return null;
    });
  }

  /**
   * 以系统身份执行：行级租户实体不再按租户过滤。
   *
   * @param <T> 返回类型
   * @param reason 原因（记录日志，必填）
   * @param action 操作
   * @return 操作结果
   */
  public static <T> T runAsSystem(final String reason, final Supplier<T> action) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("runAsSystem requires a reason");
    }
    log.debug("enter system data scope: {}", reason);
    return run(new Frame(null, true, reason), action);
  }

  /**
   * 以系统身份执行。
   *
   * @param reason 原因（记录日志，必填）
   * @param action 操作
   */
  public static void runAsSystem(final String reason, final Runnable action) {
    runAsSystem(reason, () -> {
      action.run();
      return null;
    });
  }

  private static <T> T run(final Frame frame, final Supplier<T> action) {
    Objects.requireNonNull(action, "action");
    final Deque<Frame> frames = FRAMES.get();
    frames.push(frame);
    try {
      return action.get();
    } finally {
      frames.pop();
      if (frames.isEmpty()) {
        FRAMES.remove();
      }
    }
  }

  /**
   * @return 当前是否为系统作用域
   */
  public static boolean isSystem() {
    final Frame top = FRAMES.get().peek();
    return top != null && top.system();
  }

  /**
   * 当前租户：显式作用域优先，系统作用域为空，否则取请求上下文。
   *
   * @return 租户 ID
   */
  public static Optional<String> currentTenantId() {
    final Frame top = FRAMES.get().peek();
    if (top != null) {
      return Optional.ofNullable(top.tenantId());
    }
    if (ContextHelper.getDinoContext() == null) {
      return Optional.empty();
    }
    final String id = ContextHelper.currentTenantId();
    return id == null || id.isBlank() ? Optional.empty() : Optional.of(id);
  }

  /**
   * 当前租户，不存在时抛出 {@link MissingTenantException}。
   *
   * @param what 访问对象（用于错误信息）
   * @return 租户 ID
   */
  public static String requireTenantId(final Object what) {
    return currentTenantId().orElseThrow(() -> new MissingTenantException(
        "No tenant in current data scope for " + what
            + "; use DataScope.runAsTenant(...) or DataScope.runAsSystem(...) explicitly"));
  }

  /**
   * 捕获当前作用域，在其他线程执行时恢复。
   *
   * @param task 任务
   * @return 包装后的任务
   */
  public static Runnable wrap(final Runnable task) {
    final Frame captured = capture();
    return () -> {
      if (captured == null) {
        task.run();
      } else {
        run(captured, () -> {
          task.run();
          return null;
        });
      }
    };
  }

  /**
   * 捕获当前作用域，在其他线程执行时恢复。
   *
   * @param <T> 返回类型
   * @param task 任务
   * @return 包装后的任务
   */
  public static <T> Callable<T> wrap(final Callable<T> task) {
    final Frame captured = capture();
    return () -> {
      if (captured == null) {
        return task.call();
      }
      final Object[] holder = new Object[1];
      final Exception[] error = new Exception[1];
      run(captured, () -> {
        try {
          holder[0] = task.call();
        } catch (Exception e) {
          error[0] = e;
        }
        return null;
      });
      if (error[0] != null) {
        throw error[0];
      }
      @SuppressWarnings("unchecked")
      final T result = (T) holder[0];
      return result;
    };
  }

  private static Frame capture() {
    final Frame top = FRAMES.get().peek();
    if (top != null) {
      return top;
    }
    return currentTenantId().map(id -> new Frame(id, false, null)).orElse(null);
  }
}
