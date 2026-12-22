// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.service;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.commons.collections4.CollectionUtils;

import cn.dinodev.spring.data.meta.EntityMeta;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基础服务Service
 *
 * @author Cody Lu
 */
public interface Service<T, K extends Serializable> extends ListServiceBase<T, K> {

  /**
   * 默认批次提交数量
   */
  int DEFAULT_BATCH_SIZE = 1000;

  /**
   * 对object进行投影或者属性拷贝
   * @param <P> 源对象类型
   * @param <R> 目标对象类型
   * @param targetCls 目标对象Class
   * @param source
   * @return
   */
  <P, R> R projection(Class<R> targetCls, P source);

  /**
   * 对object进行投影或者属性拷贝
   * @param <P> 源对象类型
   * @param <R> 目标对象类型
   * @param targetCls 目标对象Class
   * @param source 源对象
   * @return
   */
  <P, R> R projection(Class<R> targetCls, Optional<P> source);

  /**
   * 对object集合进行投影或者属性拷贝
   * @param <P> 源对象类型
   * @param <R> 目标对象类型
   * @param targetCls 目标对象Class
   * @param source 源对象
   * @return
   */
  <P, R> List<R> projection(Class<R> targetCls, Collection<P> source);

  /**
   * 对Map进行投影或者属性拷贝
   * @param <O>
   * @param <P> 源对象类型
   * @param <R> 目标对象类型
   * @param targetCls 目标对象Class
   * @param source 源对象
   * @return
   */
  <O, P, R> Map<O, R> projection(Class<R> targetCls, Map<O, P> source);

  /**
   * 保存：主键为空时插入（{@code @GeneratedValue} 的 String / UUID 主键自动生成），否则按主键更新，
   * 没有匹配的记录时抛 {@link org.springframework.dao.IncorrectUpdateSemanticsDataAccessException}。
   * 主键由业务指定、可能不存在时用 {@link #saveOrUpdate} 或 {@code repository().insert}。
   *
   * @param entity 实体对象
   * @return 返回保存的对象
   */
  @Transactional(rollbackFor = Exception.class)
  default <S extends T> S save(S entity) {
    if (hasEmptyId(entity)) {
      repository().insert(entity);
    } else {
      updateOrThrow(entity);
    }
    return entity;
  }

  /**
   * 主键为空（null 或空字符串）。
   *
   * @param entity 实体
   * @return 是否为空
   */
  default boolean hasEmptyId(T entity) {
    var id = repository().entityMeta().requireIdColumn().get(entity);
    return id == null || id instanceof String text && text.isEmpty();
  }

  private void updateOrThrow(T entity) {
    if (!repository().update(entity)) {
      throw new org.springframework.dao.IncorrectUpdateSemanticsDataAccessException(
          "No row updated for " + entity.getClass().getSimpleName() + " id="
              + repository().entityMeta().requireIdColumn().get(entity));
    }
  }


  /**
   * 插入（批量）
   *
   * @param entityList 实体对象集合
   * @return 是否插入成功
   */
  @Transactional(rollbackFor = Exception.class)
  default boolean saveBatch(Collection<T> entityList) {
    return saveBatch(entityList, DEFAULT_BATCH_SIZE);
  }

  /**
   * 批量保存，语义同 {@link #save}：主键为空的批量插入，其余逐条更新（不存在则抛异常）。
   *
   * @param entityList 实体对象集合
   * @param batchSize  插入批次数量
   * @return 是否全部保存
   */
  @Transactional(rollbackFor = Exception.class)
  boolean saveBatch(Collection<T> entityList, int batchSize);

  /**
   * 批量修改插入
   *
   * @param entityList 实体对象集合
   * @return 是否插入成功
   */
  @Transactional(rollbackFor = Exception.class)
  default boolean saveOrUpdateBatch(Collection<T> entityList) {
    return saveOrUpdateBatch(entityList, DEFAULT_BATCH_SIZE);
  }

  /**
   * 批量插入或更新（upsert）：主键不存在的插入，存在的更新。
   *
   * @param entityList 实体对象集合
   * @param batchSize  每次的数量
   * @return 是否全部保存
   */
  @Transactional(rollbackFor = Exception.class)
  boolean saveOrUpdateBatch(Collection<T> entityList, int batchSize);

  /**
   * 根据 ID 删除
   *
   * @param id 主键ID
   * @return 是否删除成功
   */
  @Transactional(rollbackFor = Exception.class)
  default boolean removeById(K id) {
    return repository().deleteById(id);
  }


  /**
   * 删除（根据ID 批量删除）
   *
   * @param idList 主键ID列表
   * @return 是否删除成功
   */
  default void removeByIds(Collection<K> idList) {
    if (CollectionUtils.isEmpty(idList)) {
      return;
    }
    repository().deleteAllById(idList);
  }


  /**
   * 根据 ID 修改。
   *
   * @param entity 实体对象
   * @return 保存的实体对象
   * @throws org.springframework.dao.IncorrectUpdateSemanticsDataAccessException 没有匹配的记录（不存在或已被作用域过滤）
   */
  default <S extends T> S updateById(S entity) {
    updateOrThrow(entity);
    return entity;
  }


  /**
   * 根据ID 批量更新
   *
   * @param entityList 实体对象集合
   * @return 保存的实体对象
   */
  @Transactional(rollbackFor = Exception.class)
  default boolean updateBatchById(Collection<T> entityList) {
    return updateBatchById(entityList, DEFAULT_BATCH_SIZE);
  }

  /**
   * 根据ID 批量更新
   *
   * @param entityList 实体对象集合
   * @param batchSize  更新批次数量
   * @return 是否保存成功
   */
  @Transactional(rollbackFor = Exception.class)
  default boolean updateBatchById(Collection<T> entityList, int batchSize) {
    entityList.forEach(this::updateById);
    return true;
  }

  /**
   * 插入或更新（upsert）：主键为空或记录不存在时插入，否则更新。
   *
   * @param entity 实体对象
   * @return 保存的实体对象
   */
  @Transactional(rollbackFor = Exception.class)
  default <S extends T> S saveOrUpdate(S entity) {
    if (isNew(entity)) {
      repository().insert(entity);
    } else {
      updateOrThrow(entity);
    }
    return entity;
  }

  /**
   * 状态设置
   * @param ids
   * @param status
   * @return 更新记录数
   */
  @Transactional(rollbackFor = Exception.class)
  default long updateStatusByIds(Collection<K> ids, String status) {
    return repository().updateStatusByIds(ids, status);
  }

  /**
   * 状态设置
   * @param id
   * @param status
   * @return 更新记录数
   */
  @Transactional(rollbackFor = Exception.class)
  default long updateStatusById(K id, String status) {
    return repository().updateStatusById(id, status) ? 1 : 0;
  }


  /**
   * 根据 ID 查询
   *
   * @param id 主键ID
   * @return Entity对象，如果查询不到返回null
   */
  default T getById(K id) {
    return repository().getById(id);
  }


  /**
   * 根据 ID 查询
   *
   * @param id 主键ID
   * @param clazz 查询的映射
   * @return Entity对象，如果查询不到返回null
   */
  default <O> O getById(K id, Class<O> clazz) {
    return this.projection(clazz, repository().getById(id));
  }

  /**
   * 判断实体是否为新实体：主键为空，或主键在当前作用域内不存在。
   *
   * @param entity 实体
   * @return 是否新实体
   */
  default boolean isNew(T entity) {
    var id = repository().entityMeta().requireIdColumn().get(entity);
    return id == null || !repository().existsById(repository().keyClass().cast(id));
  }

  /**
   * 查询总记录数
   *
   * @return 记录数
   */
  default long count() {
    return repository().count();
  }

  /**
  * 查询状态为有效的记录数
  *
  * @return
  */
  default long countOk() {
    var repo = repository();
    return repo.count(repo.select().eq(repo.column(EntityMeta.STATUS_COLUMN), "ok"));
  }


  /**
   * 根据 自定义查询条件，查询总记录数
   *
   * @param query 查询条件组装
   * @return
   */
  default long count(CustomQuery query) {
    return repository().count(query.buildSql(repository().select("t")));
  }


  /**
   * 检查是否存在记录
   * @param id 主键ID
   * @return 是否存在
   */
  default boolean exists(K id) {
    return repository().existsById(id);
  }

  /**
   * 根据条件检查是否存在记录
   * @param search 查询条件
   * @return 是否存在
   */
  default boolean exists(CustomQuery search) {
    return repository().exists(search.buildSql(repository().select("t")));
  }


}
