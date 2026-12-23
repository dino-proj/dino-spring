// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0
package cn.dinodev.spring.core.modules.task;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * @author Cody Lu
 */
public interface TaskRepository extends DinoRepository<TaskEntityBase, String> {

  /**
   * 更新任务消息
   *
   * @param id 任务ID
   * @param msg 消息
   */
  default void updateTaskMsg(String id, String msg) {
    updateById(id, "task_msg", msg);
  }

  /**
   * 更新任务进度
   *
   * @param id 任务ID
   * @param progress 进度
   */
  default void updateTaskProgress(String id, int progress) {
    updateById(id, "task_progress", progress);
  }

  /**
   * 更新任务当前步骤
   *
   * @param id 任务ID
   * @param step 步骤
   */
  default void updateTaskStep(String id, int step) {
    updateById(id, "task_current_step", step);
  }
}
