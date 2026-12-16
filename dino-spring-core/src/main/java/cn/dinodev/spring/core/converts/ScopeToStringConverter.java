// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.converts;

import java.util.Set;

import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.stereotype.Component;

import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.commons.utils.TypeUtils;

/**
 * 将Scope写入数据库时，转换为Scope的名称
 *
 * @author Cody Lu
 */
@Component
@WritingConverter
public class ScopeToStringConverter implements GenericConverter {

  @Override
  public Set<ConvertiblePair> getConvertibleTypes() {
    return Set.of(new ConvertiblePair(Scope.class, String.class));
  }

  @Override
  public Object convert(Object source, TypeDescriptor sourceType, TypeDescriptor targetType) {
    if (source == null) {
      return null;
    }
    return TypeUtils.<Scope>cast(source).getName();
  }

}
