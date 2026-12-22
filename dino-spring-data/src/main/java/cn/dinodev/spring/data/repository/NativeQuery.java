// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.repository;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式原生 SQL，标注在仓库接口的抽象方法上，规则与 {@link DinoRepository#nativeQuery} 相同（租户防护、不追加逻辑删除条件）。
 *
 * <ul>
 *   <li>参数：SQL 中的 {@code :name} 按同名方法参数绑定（编译需开启 {@code -parameters}）；值为 null 时按参数声明类型绑定
 *       带类型的 null，集合参数自动展开。启动时校验占位符与参数一一对应。</li>
 *   <li>返回：{@code List / Collection<R>}、{@code Optional<R>}、单值 {@code R}（无结果为 null，多于一条抛异常）；
 *       {@code R} 可以是实体、接口 / DTO 投影或简单类型。</li>
 *   <li>修改语句（以 INSERT / UPDATE / DELETE / MERGE 开头且不含 RETURNING，或 {@link #modifying()} 为 true）返回影响行数
 *       （{@code int / long / void}）；带 RETURNING 的按查询返回结果行。</li>
 * </ul>
 *
 * <pre>{@code
 * @NativeQuery("SELECT DISTINCT ON (user_id) * FROM countdown_record WHERE biz_type = :bizType ORDER BY user_id")
 * List<CountdownRecordEntity> listLatest(String bizType);
 * }</pre>
 *
 * <p>只用于构建器难以表达的 SQL；简单条件请使用派生查询或 default 方法中的作用域构建器。
 *
 * @author Cody Lu
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NativeQuery {

  /**
   * 原生 SQL，参数使用命名占位符 {@code :name}。
   *
   * @return SQL
   */
  String value();

  /**
   * 是否为修改语句；以 INSERT / UPDATE / DELETE / MERGE 开头时自动识别，{@code WITH ... UPDATE} 等需显式指定。
   *
   * @return 是否修改语句
   */
  boolean modifying() default false;
}
