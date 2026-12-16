// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.converts;

import java.util.Set;

import org.postgresql.util.PGobject;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.core.sys.config.ConfigValue;
import lombok.RequiredArgsConstructor;

/**
 * 从数据库读取配置值时，将PostgreSQL的json类型反序列化为配置值
 *
 * @author Cody Lu
 */
@Component
@ReadingConverter
@RequiredArgsConstructor
public class PGobjectToConfigValueConverter implements GenericConverter {

  private final ObjectMapper objectMapper;

  @Override
  public Set<ConvertiblePair> getConvertibleTypes() {
    return Set.of(new ConvertiblePair(PGobject.class, ConfigValue.class));
  }

  @Override
  public Object convert(Object source, TypeDescriptor sourceType, TypeDescriptor targetType) {
    var json = source == null ? null : TypeUtils.<PGobject>cast(source).getValue();
    if (json == null) {
      return ConfigValue.of(null);
    }
    try {
      return ConfigValue.of(objectMapper.readValue(json, Object.class));
    } catch (JsonProcessingException e) {
      throw new ConversionFailedException(sourceType, targetType, source, e);
    }
  }

}
