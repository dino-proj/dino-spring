// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.converts;

import java.sql.SQLException;
import java.util.Set;

import org.postgresql.util.PGobject;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.core.convert.converter.GenericConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import cn.dinodev.spring.commons.utils.TypeUtils;
import cn.dinodev.spring.core.sys.config.ConfigValue;
import lombok.RequiredArgsConstructor;

/**
 * 将配置值写入数据库时，序列化为PostgreSQL的json类型
 *
 * @author Cody Lu
 */
@Component
@WritingConverter
@RequiredArgsConstructor
public class ConfigValueToPGobjectConverter implements GenericConverter {

  private final ObjectMapper objectMapper;

  @Override
  public Set<ConvertiblePair> getConvertibleTypes() {
    return Set.of(new ConvertiblePair(ConfigValue.class, PGobject.class));
  }

  @Override
  public Object convert(Object source, TypeDescriptor sourceType, TypeDescriptor targetType) {
    if (source == null) {
      return null;
    }
    try {
      var pg = new PGobject();
      pg.setType("json");
      pg.setValue(objectMapper.writeValueAsString(TypeUtils.<ConfigValue>cast(source).getValue()));
      return pg;
    } catch (JsonProcessingException | SQLException e) {
      throw new ConversionFailedException(sourceType, targetType, source, e);
    }
  }

}
