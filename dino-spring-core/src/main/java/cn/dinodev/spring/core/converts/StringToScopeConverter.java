// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.converts;

import java.util.Set;

import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.stereotype.Component;

import cn.dinodev.spring.commons.Scope;
import cn.dinodev.spring.commons.utils.TypeUtils;

/**
 * 从数据库读取Scope时，根据名称解析为Scope
 *
 * @author Cody Lu
 */
@Component
@ReadingConverter
public class StringToScopeConverter implements GenericConverter {

  @Override
  public Set<ConvertiblePair> getConvertibleTypes() {
    return Set.of(new ConvertiblePair(String.class, Scope.class));
  }

  @Override
  public Object convert(Object source, TypeDescriptor sourceType, TypeDescriptor targetType) {
    if (source == null) {
      return null;
    }
    return Scope.DEFAULT.of(TypeUtils.cast(source));
  }

}
