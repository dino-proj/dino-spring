// Copyright 2025 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.domain;

/**
 * 逻辑删除实体标记（实体必须继承 {@link EntityBase}）。
 * <p>
 * 仓库的查询与更新自动追加 {@code status <> 'deleted'}，删除改为 {@code UPDATE ... SET status = 'deleted'}；
 * 需要访问已删除数据时使用 {@code repository.withDeleted()}（租户隔离仍然生效）。
 *
 * @author JL
 */
public interface LogicalDelete {
}
