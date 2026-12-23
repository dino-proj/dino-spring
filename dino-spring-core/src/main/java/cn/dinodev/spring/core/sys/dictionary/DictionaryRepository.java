// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.dictionary;


import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 */

public interface DictionaryRepository extends DinoRepository<DictionaryEntityBase, Long> {

  /**
   * @param key 字典 key
   * @return 是否存在
   */
  boolean existsByKey(String key);
}
