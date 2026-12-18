// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.id.impl;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import cn.dinodev.spring.data.domain.IdService;
import cn.dinodev.sql.dialect.Dialect;

/**
 *
 * @author Cody Lu
 */

@Service
public class IdServiceImpl implements IdService {

  @Autowired
  JdbcTemplate jdbcTemplate;

  @Autowired
  Dialect dialect;

  @Override
  public Long genId() {
    return jdbcTemplate.queryForObject(dialect.getSequenceNextValSql("sys_seq_id"), Long.class);
  }

  @Override
  public String genUUID() {
    if (dialect.supportsUuid()) {
      return jdbcTemplate.queryForObject(dialect.getSelectUuidSql(), String.class);
    } else {
      return UUID.randomUUID().toString();
    }
  }

}
