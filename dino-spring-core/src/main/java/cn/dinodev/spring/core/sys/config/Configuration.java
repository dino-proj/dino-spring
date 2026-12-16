// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.config;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Transient;

import com.fasterxml.jackson.annotation.JsonIgnore;

import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.data.domain.TenantRowEntityBase;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;
import lombok.experimental.FieldNameConstants;

/**
 *
 * @author Cody Lu
 */

@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@FieldNameConstants
@MappedSuperclass
public class Configuration extends TenantRowEntityBase<Long> {

  @Column(name = "scope", nullable = false)
  private Scope scope;

  @Column(name = "scope_value")
  private String scopeValue;

  @Column(name = "conf_key", nullable = false, length = 1024)
  private String key;

  @JsonIgnore
  @Schema(hidden = true)
  @Column(name = "conf_value", columnDefinition = "json NOT NULL")
  private ConfigValue rawValue = ConfigValue.of(null);

  /**
   * 配置值，实际存储在 {@link #rawValue} 中
   * @return 配置值
   */
  @Transient
  @Schema(implementation = Object.class, type = "json", description = "可以是原始类型，比如数字、字符串、布尔等，也可以是数组、json对象")
  public Object getValue() {
    return rawValue == null ? null : rawValue.getValue();
  }

  /**
   * 设置配置值
   * @param value 配置值
   * @return this
   */
  @Transient
  public Configuration setValue(Object value) {
    this.rawValue = ConfigValue.of(value);
    return this;
  }

}
