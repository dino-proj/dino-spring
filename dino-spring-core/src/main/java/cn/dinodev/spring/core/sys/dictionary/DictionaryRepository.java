// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.dictionary;

import java.util.List;

import cn.dinodev.spring.data.dao.CrudRepositoryBase;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author Cody Lu
 */

public interface DictionaryRepository extends CrudRepositoryBase<DictionaryEntity, Long> {

  /**
   * 查询字典项列表
   * @param key
   * @return
   */
  @Query("SELECT * FROM sys_dictionary_item WHERE key = :key ORDER BY order_num")
  List<DictItemEntity> listDictItems(String key);

  /**
   * 查询字典项
   * @param key
   * @param code
   * @return
   */
  @Query("SELECT * FROM sys_dictionary_item WHERE key = :key AND item_code = :code")
  DictItemEntity getDictItem(String key, String code);

  /**
   * 删除字典项
   * @param key
   * @param code
   * @return
   */
  @Modifying
  @Transactional(rollbackFor = Exception.class)
  @Query("DELETE FROM sys_dictionary_item WHERE key = :key AND item_code = :code")
  long deleteDictItem(String key, String code);

  /**
   * 清楚字典项所有数据
   * @param key
   * @return
   */
  @Modifying
  @Transactional(rollbackFor = Exception.class)
  @Query("DELETE FROM sys_dictionary_item WHERE key = :key")
  long deleteDictItems(String key);
}
