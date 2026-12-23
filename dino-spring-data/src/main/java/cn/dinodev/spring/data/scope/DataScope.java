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
import cn.dinodev.spring.commons.context.ContextPropagation;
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
 * 作用域可嵌套，退出时自动恢复。跨线程执行时使用 {@link #wrap(Runnable)} / {@link #wrap(Callable)}（即 {@link ContextPropagation}）传递，
 * 框架注册的 {@code TaskDecorator} 会自动应用于 Spring 管理的线程池。
 *
 * @author Cody Lu
 * @since 2026-12-17
 */
@Slf4j
public final class DataScope {

  private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

  static {
    // 显式作用域（runAsTenant / runAsSystem）随任务传播；请求上下文中的租户由 DinoContext 自己传播
    ContextPropagation.register(new ContextPropagation.Propagator() {
      @Override
      public Object capture() {
        final Deque<Frame> frames = FRAMES.get();
        return frames.isEmpty() ? null : new ArrayDeque<>(frames);
      }

      @Override
      public void restore(final Object snapshot) {
        if (snapshot == null) {
          FRAMES.remove();
        } else {
          @SuppressWarnings("unchecked")
          final Deque<Frame> frames = (Deque<Frame>) snapshot;
          FRAMES.set(new ArrayDeque<>(frames));
        }
      }
    });
  }

  /** 应用是否允许没有租户，见 {@link #setTenantOptional(boolean)}。 */
  private static volatile boolean tenantOptional;

  private DataScope() {
  }

  /**
   * 设置没有租户时的处理方式，由配置 {@code dino.spring.data.tenant-optional} 在启动时调用。
   *
   * <p>默认 false：没有租户时访问租户实体抛 {@link MissingTenantException}。不使用多租户的应用设为 true，
   * 没有租户时等同系统作用域（不按租户过滤）；有租户时隔离规则不变。多租户应用不要开启。
   *
   * @param optional 是否允许没有租户
   */
  public static void setTenantOptional(final boolean optional) {
    tenantOptional = optional;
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
    return top == null ? tenantOptional && currentTenantId().isEmpty() : top.system();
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
   * 捕获当前线程的全部上下文（数据作用域、用户 / 租户、认证会话等），在其他线程执行时恢复。
   *
   * @param task 任务
   * @return 包装后的任务
   * @see ContextPropagation#wrap(Runnable)
   */
  public static Runnable wrap(final Runnable task) {
    return ContextPropagation.wrap(task);
  }

  /**
   * 捕获当前线程的全部上下文，在其他线程执行时恢复。
   *
   * @param <T> 返回类型
   * @param task 任务
   * @return 包装后的任务
   * @see ContextPropagation#wrap(Callable)
   */
  public static <T> Callable<T> wrap(final Callable<T> task) {
    return ContextPropagation.wrap(task);
  }
}
