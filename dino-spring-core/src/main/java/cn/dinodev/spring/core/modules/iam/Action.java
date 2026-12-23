// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.modules.iam;

import java.io.Serializable;

import cn.dinodev.spring.commons.data.ValueLabel;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 *
 * @author Cody Lu
 * @date 2022-04-12 14:21:19
 */

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Action implements ValueLabel<String>, Serializable {

  @Schema(description = "权限：如user:create，多个操作用逗号分隔，如user:create,update")
  private String value;

  @Schema(description = "权限名字：如 “创建")
  private String label;

}
