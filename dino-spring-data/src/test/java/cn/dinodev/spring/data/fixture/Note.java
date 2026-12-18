// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.data.fixture;

import java.util.List;

import cn.dinodev.spring.data.domain.LogicalDelete;
import cn.dinodev.spring.data.domain.TenantRowEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 行级租户 + 逻辑删除 + JSON 列 + 保留字列。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@Table(name = "t_note")
public class Note extends TenantRowEntityBase<Long> implements LogicalDelete {

  private static final long serialVersionUID = 1L;

  private String title;

  @Column(name = "tags", columnDefinition = "jsonb")
  private List<String> tags;

  private Level level;

  private Grade grade;

  @Column(name = "extra", columnDefinition = "jsonb")
  private Object extra;

  @Column(name = "order")
  private Integer order;

  @Transient
  private String ignored;

  /**
   * 级别。
   */
  public enum Level {
    /** 低。 */
    LOW,
    /** 高。 */
    HIGH
  }

  /**
   * 通过字符串转换器存储的枚举（数据库值为 code，而不是 name()）。
   */
  public enum Grade {
    /** 高。 */
    HIGH("g_high");

    private final String code;

    Grade(final String code) {
      this.code = code;
    }

    /**
     * @return 数据库值
     */
    public String getCode() {
      return code;
    }
  }

  /**
   * @param title 标题
   */
  public Note(final String title) {
    this.title = title;
  }
}
