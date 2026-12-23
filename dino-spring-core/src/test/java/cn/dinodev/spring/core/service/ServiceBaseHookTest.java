// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.meta.EntityMeta;
import cn.dinodev.spring.data.repository.DinoRepository;
import jakarta.persistence.Table;

@DisplayName("ServiceBase 扩展点")
class ServiceBaseHookTest {

  @Table(name = "t_hook")
  public static class HookEntity extends EntityBase<Long> {
    private static final long serialVersionUID = 1L;
  }

  static class HookService extends ServiceBase<HookEntity, Long> {
    final List<String> calls = new ArrayList<>();
    final DinoRepository<HookEntity, Long> repo;

    @SuppressWarnings("unchecked")
    HookService() {
      repo = mock(DinoRepository.class);
      when(repo.entityMeta()).thenReturn(EntityMeta.of(HookEntity.class));
      when(repo.keyClass()).thenReturn(Long.class);
      when(repo.insert(any())).thenAnswer(inv -> inv.getArgument(0));
      when(repo.update(any())).thenReturn(true);
    }

    @Override
    public DinoRepository<HookEntity, Long> repository() {
      return repo;
    }

    @Override
    protected void beforeSaveEntity(HookEntity entity) {
      calls.add("save");
    }

    @Override
    protected void beforeUpdateEntity(HookEntity entity) {
      calls.add("update");
    }
  }

  @Test
  @DisplayName("save / saveBatch 逐个实体调用 beforeSaveEntity，updateById 调用 beforeUpdateEntity")
  void hooksAreCalled() {
    var service = new HookService();
    service.save(new HookEntity());
    service.saveBatch(List.of(new HookEntity(), new HookEntity()));
    service.updateById(new HookEntity());
    assertThat(service.calls).containsExactly("save", "save", "save", "update");
  }

  @Test
  @DisplayName("updateById 没有匹配的记录时抛 IncorrectUpdateSemanticsDataAccessException")
  void updateByIdMissingRowThrows() {
    var service = new HookService();
    when(service.repo.update(any())).thenReturn(false);
    var entity = new HookEntity();
    entity.setId(7L);
    assertThatThrownBy(() -> service.updateById(entity))
        .isInstanceOf(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class)
        .hasMessageContaining("id=7");
  }

  @Test
  @DisplayName("save 严格语义：主键为空插入，有主键必须更新成功；saveOrUpdate 为 upsert；saveBatch 同 save")
  void strictSaveAndUpsert() {
    var service = new HookService();
    var fresh = new HookEntity();
    service.save(fresh);
    org.mockito.Mockito.verify(service.repo).insert(fresh);

    var existing = new HookEntity();
    existing.setId(1L);
    when(service.repo.update(existing)).thenReturn(false);
    assertThatThrownBy(() -> service.save(existing))
        .isInstanceOf(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class);
    assertThatThrownBy(() -> service.saveBatch(List.of(existing)))
        .isInstanceOf(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class);

    var assigned = new HookEntity();
    assigned.setId(2L);
    when(service.repo.existsById(2L)).thenReturn(false);
    service.saveOrUpdate(assigned);
    org.mockito.Mockito.verify(service.repo).insert(assigned);
    assertThat(service.calls).containsOnly("save");
  }

  @Test
  @DisplayName("save / saveBatch 刷新 updateAt：由其他实体复制而来的旧时间不会入库")
  void updateAtRefreshed() {
    var service = new HookService();
    var copied = new HookEntity();
    copied.setUpdateAt(new java.util.Date(0));
    var batched = new HookEntity();
    batched.setUpdateAt(new java.util.Date(0));
    service.save(copied);
    service.saveBatch(List.of(batched));
    assertThat(copied.getUpdateAt()).isAfter(new java.util.Date(0));
    assertThat(batched.getUpdateAt()).isAfter(new java.util.Date(0));
  }
}
