// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import java.util.List;

import cn.dinodev.spring.data.repository.DinoRepository;

/**
 *
 * @author Cody Lu
 * @date 2022-05-04 23:19:34
 */

public interface ActionGroupRepository extends DinoRepository<ActionGroupEntity, Long> {

  /**
   * 查询通用及指定用户类型的功能组
   *
   * @param userType 用户类型
   * @param cls 结果类型
   * @return 功能组
   */
  default List<ActionGroupVo> findAllByUserType(String userType, Class<ActionGroupVo> cls) {
    var userTypeCol = column("user_type");
    return queryList(select().anyOf(g -> g.isNull(userTypeCol).eq(userTypeCol, userType)), cls);
  }

}
