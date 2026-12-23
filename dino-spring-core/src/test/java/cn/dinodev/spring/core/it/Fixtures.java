// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.it;

import cn.dinodev.spring.core.modules.category.CategoryEntityBase;
import cn.dinodev.spring.core.modules.category.CategoryRepository;
import cn.dinodev.spring.core.modules.category.CategoryService;
import cn.dinodev.spring.core.modules.category.TreeNode;
import cn.dinodev.spring.core.sys.config.ConfigurationEntityBase;
import cn.dinodev.spring.core.sys.config.ConfigurationRepository;
import cn.dinodev.spring.core.sys.config.ConfigurationService;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import cn.dinodev.spring.data.repository.DinoRepository;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 抽象分类 / 配置服务的具体实现（core 只提供基类）。
 */
final class Fixtures {

  private Fixtures() {
  }

  /** 测试分类。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "it_category")
  public static class ItCategory extends CategoryEntityBase {
    private static final long serialVersionUID = 1L;
  }

  /** 测试分类仓库。 */
  public interface ItCategoryRepository extends CategoryRepository<ItCategory> {
  }

  /** 测试分类服务。 */
  public static class ItCategoryService extends CategoryService<ItCategory, TreeNode> {

    private final ItCategoryRepository repository;

    ItCategoryService(final ItCategoryRepository repository) {
      this.repository = repository;
    }

    @Override
    public DinoRepository<ItCategory, Long> repository() {
      return repository;
    }

    @Override
    public cn.dinodev.spring.commons.page.Page<TreeNode> findCategory(final Long parentId, final String keyword,
        final cn.dinodev.spring.commons.page.PageRequest page) {
      throw new UnsupportedOperationException();
    }
  }

  /** 测试配置。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "it_config")
  public static class ItConfig extends ConfigurationEntityBase implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String tenantId;
  }

  /** 测试配置仓库。 */
  public interface ItConfigRepository extends ConfigurationRepository<ItConfig> {
  }

  /** 测试配置服务。 */
  public static class ItConfigService extends ConfigurationService<ItConfig> {

    private final ItConfigRepository repository;

    ItConfigService(final ItConfigRepository repository) {
      this.repository = repository;
    }

    @Override
    public ConfigurationRepository<ItConfig> configRepository() {
      return repository;
    }

    @Override
    public DinoRepository<ItConfig, Long> repository() {
      return repository;
    }
  }
}
