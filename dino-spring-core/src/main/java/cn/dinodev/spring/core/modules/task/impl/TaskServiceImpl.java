// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.task.impl;

import java.time.Duration;
import java.util.function.Predicate;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;

import cn.dinodev.spring.commons.context.ContextPropagation;
import cn.dinodev.spring.commons.utils.AsyncWorker;
import cn.dinodev.spring.commons.utils.TaskObserver;
import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.core.modules.task.TaskEntityBase;
import cn.dinodev.spring.core.modules.task.TaskRepository;
import cn.dinodev.spring.core.modules.task.TaskService;
import cn.dinodev.spring.core.modules.task.TaskVo;
import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.repository.DinoRepository;
import cn.dinodev.spring.data.domain.IdService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author Cody Lu
 */

@Slf4j
@Service
@RequiredArgsConstructor
public class TaskServiceImpl extends ServiceBase<TaskEntityBase, String> implements TaskService {

  private final TaskRepository taskRepository;

  private final IdService idService;

  private final AsyncWorker asyncWorker;

  @Override
  public DinoRepository<TaskEntityBase, String> repository() {
    return taskRepository;
  }

  @Override
  public TaskVo getTaskInfo(String id) {
    return projection(TaskVo.class, taskRepository.findById(id));
  }

  @Override
  public TaskVo runTask(@Nonnull String name, @Nullable Duration timeout,
      @Nonnull Predicate<TaskObserver> task) {
    return createAndStart(newTask(name, timeout), timeout, task);

  }

  @Override
  public TaskVo runStepTask(String name, int totalSteps, Duration timeout, Predicate<TaskObserver> task) {

    var taskEntity = newTask(name, timeout);
    taskEntity.setTaskSteps(totalSteps);
    taskEntity.setTaskCurrentStep(1);
    return createAndStart(taskEntity, timeout, task);
  }

  private TaskEntityBase newTask(String name, Duration timeout) {
    var taskEntity = newEntity();
    taskEntity.setId(idService.genUUID());
    taskEntity.setTaskName(name);
    taskEntity.setTaskProgress(0);
    taskEntity.setTaskTimeout(timeout == null ? -1L : timeout.toMillis());
    taskEntity.setStatus(Code.TASK.INIT.getName());
    return taskEntity;
  }

  private TaskVo createAndStart(TaskEntityBase newTask, Duration timeout, Predicate<TaskObserver> task) {
    var taskEntity = this.taskRepository.insert(newTask);
    startTask(taskEntity, timeout, task);
    return projection(TaskVo.class, taskEntity);
  }

  private void startTask(TaskEntityBase taskEntity, Duration timeout, Predicate<TaskObserver> task) {
    var taskObserver = new TaskObserverImpl(taskEntity.getId(), timeout);

    // 在调用时捕获上下文：事务提交后 DataScope 等作用域可能已经退出
    var job = ContextPropagation.wrap(() -> execute(taskObserver, task));
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      asyncWorker.exec(job);
      return;
    }
    // 任务记录提交后其他线程才可见；事务回滚则不执行
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        asyncWorker.exec(job);
      }
    });
  }

  private void execute(TaskObserver taskObserver, Predicate<TaskObserver> task) {
    try {
      taskObserver.updateStatus(TaskObserver.TaskStatus.RUNNING);
      taskObserver.updateStatus(task.test(taskObserver) ? TaskObserver.TaskStatus.SUCCEED
          : TaskObserver.TaskStatus.FAILED);
    } catch (RuntimeException e) {
      log.error("task {} failed", taskObserver.getId(), e);
      // 先更新状态：错误信息可能超过列长度而保存失败
      taskObserver.updateStatus(TaskObserver.TaskStatus.FAILED);
      taskObserver.setMsg(e.getMessage());
    }
  }

  @Override
  public long updateStatusById(String id, String taskStatus) {
    TaskEntityBase entity = getById(id);
    entity.setStatus(taskStatus);
    TaskEntityBase updateById = updateById(entity);
    return updateById == null ? 0 : 1;
  }

  /**
   * 任务观察者实现
   * <p>用于监控和更新任务的执行状态、进度和超时</p>
   * 
   * @author Cody Lu
   */
  @RequiredArgsConstructor
  private class TaskObserverImpl implements TaskObserver {
    @Nonnull
    private final String taskId;

    @Nullable
    private final Duration timeout;

    private final Long startAt = System.currentTimeMillis();

    @Override
    public String getId() {
      return taskId;
    }

    @Override
    public void setMsg(String msg) {
      taskRepository.updateTaskMsg(taskId, msg);
    }

    @Override
    public void updateProgress(int progress) {
      taskRepository.updateTaskProgress(taskId, progress);
    }

    @Override
    public boolean isTimeout() {
      return timeout != null && startAt + timeout.toMillis() < System.currentTimeMillis();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(TaskStatus status) {
      switch (status) {
        case INIT -> updateStatusById(taskId, Code.TASK.INIT.getName());
        case RUNNING -> updateStatusById(taskId, Code.TASK.RUNNING.getName());
        case SUCCEED -> {
          updateStatusById(taskId, Code.TASK.SUCCEED.getName());
          taskRepository.updateTaskProgress(taskId, 100);
        }
        case FAILED -> {
          updateStatusById(taskId, Code.TASK.FAILED.getName());
          taskRepository.updateTaskProgress(taskId, 100);
        }
      }
    }

    @Override
    public void updateStep(int step) {
      taskRepository.updateTaskStep(taskId, step);
    }

  }

}
