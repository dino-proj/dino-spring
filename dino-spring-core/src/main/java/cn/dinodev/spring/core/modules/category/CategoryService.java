// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.category;

import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.data.domain.TenantLevel;
import cn.dinodev.spring.core.entity.Code;
import cn.dinodev.spring.core.service.CategoryServiceBase;
import cn.dinodev.spring.core.service.impl.ServiceBase;

import jakarta.annotation.Nullable;
import java.util.List;

/**
 *
 * @author Cody Lu
 * @author JL
 */
public abstract class CategoryService<E extends CategoryEntityBase, N extends TreeNode> extends ServiceBase<E, Long>
    implements CategoryServiceBase<N> {

  @Override
  public List<N> findCategory(@Nullable Long parentId, @Nullable String keyword) {
    if (parentId == null) {
      parentId = 0L;
    }
    var repo = repository();
    var sql = repo.select("t1");
    var sameTenant = repo.entityMeta().getTenantLevel() == TenantLevel.ROW ? " AND t2.tenant_id = t1.tenant_id" : "";
    sql.leftJoinRaw(repo.table(), "t2", "t1.id = t2.parent_id AND t2.status = ?" + sameTenant,
        Code.STATUS.OK.name().toLowerCase());
    sql.column("t1.id", "value").column("t1.name", "label").column("t1.icon")
        .columnRawAs("count(t2.id)", "child_count");
    sql.eqIfNotNull("t1.parent_id", parentId);
    sql.like("t1.name", keyword);
    sql.eq("t1.status", Code.STATUS.OK.name().toLowerCase());
    sql.groupBy("t1.id");
    return repo.queryList(sql, TypeUtils.getGenericSuperclassParamClass(this, CategoryService.class, 1));
  }

}
