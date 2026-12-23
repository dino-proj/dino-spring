// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import cn.dinodev.spring.commons.utils.AsyncWorker;
import cn.dinodev.spring.core.it.TenantEntities.TaskEntity;
import cn.dinodev.spring.core.modules.task.impl.TaskServiceImpl;
import cn.dinodev.spring.data.domain.IdService;
import cn.dinodev.spring.data.scope.DataScope;

@DisplayName("异步任务的启动时机与失败状态")
class TaskServiceStartTest {

  private final TaskRepository repository = mock(TaskRepository.class);
  private final AsyncWorker worker = mock(AsyncWorker.class);
  private final IdService ids = mock(IdService.class);
  private final TaskServiceImpl service = new TaskServiceImpl(repository, ids, worker);
  private final List<String> statuses = new ArrayList<>();
  private final List<Runnable> submitted = new ArrayList<>();
  private final TaskEntity entity = new TaskEntity();

  @BeforeEach
  void setUp() {
    entity.setId("t1");
    when(ids.genUUID()).thenReturn("t1");
    when(repository.entityClass()).thenAnswer(call -> TaskEntity.class);
    when(repository.insert(any())).thenAnswer(call -> call.getArgument(0));
    when(repository.getById("t1")).thenReturn(entity);
    when(repository.update(any())).thenAnswer(call -> statuses.add(((TaskEntityBase) call.getArgument(0)).getStatus()));
    doAnswer(call -> submitted.add(call.getArgument(0))).when(worker).exec(any(Runnable.class));
  }

  @AfterEach
  void tearDown() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  @DisplayName("事务中：提交后才启动，且保留调用时的租户作用域")
  void startsAfterCommitWithCapturedScope() {
    final List<String> tenants = new ArrayList<>();
    TransactionSynchronizationManager.initSynchronization();
    DataScope.runAsTenant("ta", () -> service.runTask("n", null,
        observer -> tenants.add(DataScope.currentTenantId().orElse(null))));
    assertEquals(0, submitted.size(), "row is not visible to other threads before commit");
    TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
    submitted.forEach(Runnable::run);
    assertEquals(List.of("ta"), tenants);
    assertEquals(List.of("running", "succeed"), statuses);
  }

  @Test
  @DisplayName("更新 RUNNING 失败、任务抛异常时都记为 FAILED")
  void failuresEndInFailedStatus() {
    when(repository.getById("t1")).thenThrow(new IllegalStateException("not visible")).thenReturn(entity);
    service.runTask("n", null, observer -> true);
    submitted.remove(0).run();
    assertEquals(List.of("failed"), statuses);

    statuses.clear();
    service.runTask("n", null, observer -> {
      throw new IllegalStateException("boom");
    });
    submitted.remove(0).run();
    assertEquals(List.of("running", "failed"), statuses);
    verify(repository).updateTaskMsg("t1", "boom");
  }
}
