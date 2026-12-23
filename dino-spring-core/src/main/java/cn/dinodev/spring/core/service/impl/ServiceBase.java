// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.service.impl;

import java.io.Serializable;
import java.lang.reflect.InvocationTargetException;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.springframework.transaction.annotation.Transactional;

import cn.dinodev.spring.commons.projection.InterfaceProjections;
import cn.dinodev.spring.commons.utils.BatchUtils;
import cn.dinodev.spring.commons.utils.ProjectionUtils;
import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.core.service.Service;
import cn.dinodev.spring.data.domain.EntityBase;
import jakarta.annotation.Nonnull;
import lombok.extern.slf4j.Slf4j;

/**
 *
 * @author Cody Lu
 */

@Slf4j
public abstract class ServiceBase<T, K extends Serializable> implements Service<T, K> {

  @Override
  public <P, R> R projection(final Class<R> cls, P obj) {
    if (Objects.isNull(obj)) {
      return null;
    }
    if (cls.isInterface()) {
      return InterfaceProjections.create(cls, obj);
    } else {
      try {
        R inst = cls.getDeclaredConstructor().newInstance();
        ProjectionUtils.projectProperties(obj, inst);
        return inst;
      } catch (InstantiationException | IllegalAccessException | IllegalArgumentException | InvocationTargetException
          | NoSuchMethodException | SecurityException e) {
        log.error("create instance of {} error", cls.getName(), e);
        throw new IllegalArgumentException("instance of class:" + cls.getName() + " connot be created", e);
      }
    }
  }

  @Override
  public <P, R> R projection(final Class<R> cls, Optional<P> optional) {
    return projection(cls, optional.orElse(null));
  }

  @Override
  public <P, R> List<R> projection(final Class<R> cls, Collection<P> list) {
    if (CollectionUtils.isEmpty(list)) {
      return Collections.emptyList();
    }
    return list.stream().map(item -> projection(cls, item)).collect(Collectors.toList());
  }

  @Override
  public <O, P, R> Map<O, R> projection(Class<R> cls, Map<O, P> map) {
    if (MapUtils.isEmpty(map)) {
      return Collections.emptyMap();
    }
    final Map<O, R> projMap = new HashMap<>(map.size());
    map.entrySet().forEach(e -> projMap.put(e.getKey(), projection(cls, e.getValue())));
    return projMap;
  }

  /**
   * 创建一个新的Entity
   */
  protected T newEntity() {
    return TypeUtils.newInstance(getEntityClass());
  }

  /** 保存即更新：实体可能由其他实体复制而来，带有来源的 updateAt；需要保留原值时直接调用仓库的 insert。 */
  private static void refreshUpdateAt(Object entity) {
    if (entity instanceof EntityBase<?> base) {
      base.setUpdateAt(new Date());
    }
  }

  @Transactional(rollbackFor = Exception.class)
  @Override
  public <S extends T> S save(S entity) {
    if (entity == null) {
      log.warn("null entity cannot be saved");
      return null;
    }
    beforeSaveEntity(entity);
    refreshUpdateAt(entity);
    return Service.super.save(entity);
  }

  @Transactional(rollbackFor = Exception.class)
  @Override
  public <S extends T> S saveOrUpdate(S entity) {
    if (entity == null) {
      log.warn("null entity cannot be saved");
      return null;
    }
    beforeSaveEntity(entity);
    refreshUpdateAt(entity);
    return Service.super.saveOrUpdate(entity);
  }

  @Transactional(rollbackFor = Exception.class)
  @Override
  public boolean saveBatch(@Nonnull Collection<T> entityList, int batchSize) {
    var saveCount = new AtomicInteger(0);
    BatchUtils.executeBatch(entityList, batchSize, batch -> {
      batch.forEach(this::beforeSaveEntity);
      batch.forEach(ServiceBase::refreshUpdateAt);
      var inserts = new java.util.ArrayList<T>();
      for (T entity : batch) {
        if (hasEmptyId(entity)) {
          inserts.add(entity);
        } else {
          Service.super.save(entity);
        }
      }
      if (!inserts.isEmpty()) {
        repository().insertAll(inserts);
      }
      saveCount.addAndGet(batch.size());
    });
    return saveCount.get() == entityList.size();
  }

  @Transactional(rollbackFor = Exception.class)
  @Override
  public boolean saveOrUpdateBatch(@Nonnull Collection<T> entityList, int batchSize) {
    var saveCount = new AtomicInteger(0);
    BatchUtils.executeBatch(entityList, batchSize, batch -> {
      batch.forEach(this::beforeSaveEntity);
      batch.forEach(ServiceBase::refreshUpdateAt);
      saveCount.addAndGet(upsertChunk(batch));
    });
    return saveCount.get() == entityList.size();
  }

  /**
   * 一批实体：一次查询找出已存在的主键，新实体批量插入，已存在的逐条更新（保留乐观锁语义）。
   */
  @SuppressWarnings("unchecked")
  private int upsertChunk(Collection<? extends T> batch) {
    var repo = repository();
    var idColumn = repo.entityMeta().requireIdColumn();
    var ids = batch.stream().map(idColumn::get).filter(Objects::nonNull).map(id -> (K) id).toList();
    var existing = ids.isEmpty() ? java.util.Set.<Object>of()
        : repo.findAllById(ids).stream().map(idColumn::get).collect(Collectors.toSet());
    var inserts = new java.util.ArrayList<T>();
    for (T entity : batch) {
      var id = idColumn.get(entity);
      if (id != null && existing.contains(id)) {
        repo.update(entity);
      } else {
        inserts.add(entity);
      }
    }
    if (!inserts.isEmpty()) {
      repo.insertAll(inserts);
    }
    return batch.size();
  }

  @Transactional(rollbackFor = Exception.class)
  @Override
  public <S extends T> S updateById(S entity) {
    beforeUpdateEntity(entity);
    return Service.super.updateById(entity);
  }

  /**
   * {@link #save} / {@link #saveBatch} 写库之前的扩展点（新增与更新都会调用），用于补全业务字段。
   * 审计字段（createAt/updateAt/createBy/updateBy）由仓库自动填充，无需在此处理。
   *
   * @param entity 实体
   */
  @SuppressWarnings("PMD.EmptyMethodInAbstractClassShouldBeAbstract") // 可选扩展点，子类按需覆盖
  protected void beforeSaveEntity(T entity) {
    // 扩展点，默认不处理
  }

  /**
   * {@link #updateById} 写库之前的扩展点。
   *
   * @param entity 实体
   */
  @SuppressWarnings("PMD.EmptyMethodInAbstractClassShouldBeAbstract") // 可选扩展点，子类按需覆盖
  protected void beforeUpdateEntity(T entity) {
    // 扩展点，默认不处理
  }
}
