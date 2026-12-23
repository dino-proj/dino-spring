// Copyright 2026 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.untenanted;

import javax.sql.DataSource;

import org.mockito.Mockito;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import cn.dinodev.spring.commons.utils.AsyncWorker;
import cn.dinodev.spring.core.it.SchemaGenerator;
import cn.dinodev.spring.core.modules.iam.IamService;
import cn.dinodev.spring.core.modules.iam.RoleEntityBase;
import cn.dinodev.spring.core.modules.iam.UserRoleEntityBase;
import cn.dinodev.spring.core.modules.login.config.LoginModuleProperties;
import cn.dinodev.spring.core.modules.task.TaskEntityBase;
import cn.dinodev.spring.core.modules.task.impl.TaskServiceImpl;
import cn.dinodev.spring.core.security.config.SecurityProperties;
import cn.dinodev.spring.core.sys.token.TokenEntityBase;
import cn.dinodev.spring.core.sys.token.TokenService;
import cn.dinodev.spring.core.sys.user.UserEntityBase;
import cn.dinodev.spring.core.sys.user.UserRepositoryBase;
import cn.dinodev.spring.data.annotion.EnableDinoDataJdbc;
import cn.dinodev.spring.data.domain.IdService;
import cn.dinodev.spring.data.domain.TenantRowEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 混合使用的应用：框架实体不分租户，自己的 {@link Order} 按租户隔离；没有定义字典、钱包等实体。
 */
@Configuration
@EnableTransactionManagement(proxyTargetClass = true)
@EnableDinoDataJdbc(basePackages = { "cn.dinodev.spring.core.sys", "cn.dinodev.spring.core.modules",
    "cn.dinodev.spring.untenanted" })
@Import({ TokenService.class, IamService.class, TaskServiceImpl.class, AsyncWorker.class })
public class UntenantedApp {

  private static final String SCHEMA = "dino_untenanted";

  /** 历史表的租户列不允许为空，作为普通列保留。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "sys_token")
  public static class TokenEntity extends TokenEntityBase {
    private static final long serialVersionUID = 1L;
    @Column(name = "tenant_id", nullable = false)
    private String tenantId = "";
  }

  /** 角色。 */
  @Table(name = "iam_role")
  public static class RoleEntity extends RoleEntityBase {
    private static final long serialVersionUID = 1L;
  }

  /** 继承实体的 VO 没有 @Table，不参与绑定。 */
  public static class RoleDetail extends RoleEntityBase {
    private static final long serialVersionUID = 1L;
  }

  /** 用户角色。 */
  @Table(name = "iam_user_role")
  public static class UserRoleEntity extends UserRoleEntityBase {
    private static final long serialVersionUID = 1L;
  }

  /** 任务。 */
  @Table(name = "sys_task")
  public static class TaskEntity extends TaskEntityBase {
    private static final long serialVersionUID = 1L;
  }

  /** 用户。 */
  @Table(name = "app_user")
  public static class AppUser extends UserEntityBase<Long> {
    private static final long serialVersionUID = 1L;
  }

  /** 用户仓库。 */
  public interface AppUserRepository extends UserRepositoryBase<AppUser, Long> {
  }

  /** 按租户隔离的业务实体。 */
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "app_order")
  public static class Order extends cn.dinodev.spring.data.domain.EntityBase<Long> implements TenantRowEntity {
    private static final long serialVersionUID = 1L;
    private String name;
    private String tenantId;
  }

  /** 订单仓库。 */
  public interface OrderRepository extends cn.dinodev.spring.data.repository.DinoRepository<Order, Long> {
  }

  @Bean
  DataSource dataSource() {
    final String url = System.getenv("DINO_IT_PG_URL");
    final var ds = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA,
        System.getenv().getOrDefault("DINO_IT_PG_USER", "postgres"), System.getenv("DINO_IT_PG_PASSWORD"));
    final var jdbc = new JdbcTemplate(ds);
    jdbc.execute("CREATE SCHEMA IF NOT EXISTS " + SCHEMA);
    SchemaGenerator.ddl("cn.dinodev.spring.untenanted").forEach(jdbc::execute);
    jdbc.execute("ALTER TABLE sys_token ALTER COLUMN tenant_id SET NOT NULL");
    return ds;
  }

  @Bean
  IdService idService() {
    final var ids = Mockito.mock(IdService.class);
    Mockito.when(ids.genUUID()).thenAnswer(call -> java.util.UUID.randomUUID().toString());
    return ids;
  }

  @Bean
  JdbcTemplate jdbcTemplate(final DataSource dataSource) {
    return new JdbcTemplate(dataSource);
  }

  @Bean
  PlatformTransactionManager transactionManager(final DataSource dataSource) {
    return new DataSourceTransactionManager(dataSource);
  }

  @Bean
  LoginModuleProperties loginModuleProperties() {
    final var props = new LoginModuleProperties();
    props.setToken(new LoginModuleProperties.TokenProperties());
    return props;
  }

  @Bean
  SecurityProperties securityProperties() {
    return new SecurityProperties();
  }
}
