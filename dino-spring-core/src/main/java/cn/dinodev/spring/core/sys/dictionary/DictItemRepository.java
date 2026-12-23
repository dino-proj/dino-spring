// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.dictionary;

import java.util.List;
import java.util.Optional;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 * 字典项仓库（行级租户）。
 *
 * @author Cody Lu
 */
public interface DictItemRepository extends DinoRepository<DictItemEntityBase, Long> {

  /**
   * 查询字典的所有字典项，按 order_num 排序
   *
   * @param key 字典 key
   * @return 字典项
   */
  default List<DictItemEntityBase> listDictItems(String key) {
    return list(select().eq(column("key"), key).orderBy(column("order_num"), true));
  }

  /**
   * 查询字典项
   *
   * @param key 字典 key
   * @param code 字典项编码
   * @return 字典项
   */
  default Optional<DictItemEntityBase> getDictItem(String key, String code) {
    return findFirst(select().eq(column("key"), key).eq(column("item_code"), code));
  }

  /**
   * 删除字典项
   *
   * @param key 字典 key
   * @param code 字典项编码
   * @return 删除条数
   */
  default int deleteDictItem(String key, String code) {
    return deleteWhere(w -> w.eq(column("key"), key).eq(column("item_code"), code));
  }

  /**
   * 删除字典的所有字典项
   *
   * @param key 字典 key
   * @return 删除条数
   */
  default int deleteDictItems(String key) {
    return deleteWhere(w -> w.eq(column("key"), key));
  }

  /**
   * 修改字典 key 时，同步修改其所有字典项
   *
   * @param oldKey 原字典 key
   * @param newKey 新字典 key
   * @return 修改条数
   */
  default int renameKey(String oldKey, String newKey) {
    return execute(update().set(column("key"), newKey).eq(column("key"), oldKey));
  }
}
