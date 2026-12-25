<div align="center">
  <div><img src="./.assert/intro.svg" style="max-height:300px"  /></div>
</div>

## 🦖 Dino Spring Framework

Spring Boot是非常优秀的Java后端开发框架，其解决了很多重复开发的问题，能做到对各种常用组件的自动配置。其解决了基础依赖问题。

然而，在很多项目开发中，存在大量功能代码复用问题，Dino Spring希望从这个层面解决问题，提升业务功能的开发速度和开发质量。

Dino Spring用于快速构建前后端分离应用，支持微服务，多租户，模块化设计.

## 🎯 开发主张

- **目标：** 提高10倍开发速度；降低10倍Bug量；避免复制粘贴。

- **模块化结构：** 按照模块划分而非按照Java Class类型划分，同一个功能下的Entity、VO、Service、Repository位于同一目录结构下。

- **非必要不定义接口：** 非必要情况下，不采用Interface-Implement方式，因为大部分业务功能没有定义接口的必要，无需浪费开发时间。

- **开发不写文档：** 开发不应该再写文档，rest接口文档应在代码中完成，无需再写接口文档，前后端应尽量避免沟通，一切以rest接口文档为准。如果rest接口不够详尽明确，后端应修改代码，完善接口描述。

## 💡 版本说明
- **Java JDK:** >=25（支持虚拟线程：`spring.threads.virtual.enabled=true`）
- **Spring Framework:** 7.1
- **Spring Boot:** 4.2.1
- **Jackson:** 3（`tools.jackson`），使用 `@Jacksonized` 时需在 `lombok.config` 中加入 `lombok.jacksonized.jacksonVersion += 3`
- **HTTP 客户端:** 框架不再提供 `RestTemplate` Bean（Spring 7.1 起废弃）；使用 `spring-boot-starter-restclient` 的 `RestClient.Builder`，超时用 `spring.http.clients.connect-timeout / read-timeout` 配置

## ✨ 内置模块

### 🦖 dino-spring-common

### 🦖 dino-spring-data

基于 [dino-sql-builder](https://github.com/dino-proj/dino-sql-builder) 与 Spring JDBC 的数据访问层（不依赖 Spring Data）：

- `DinoRepository<T, K>`：仓库接口，`select()/update()/insert()` 返回已施加作用域的构建器；复杂查询写成 default 方法。构建器难以表达的 SQL 可用 `@NativeQuery` 注解方法或受限的 `nativeQuery/nativeQueryOne/nativeUpdate`（命名参数；引用租户表时须在 `DataScope.runAsSystem` 中执行）。
- 派生查询：声明 `List<UserVo> findByStatusAndAgeGreaterThanOrderByNameAsc(String status, int age)` 即可查询，
  返回接口或 DTO 时只查询对应的列，也支持 `Class<R>` 动态投影、`PageRequest` / `Sort` 参数；同样受租户与逻辑删除约束。
- 租户隔离自动生效且 fail closed：行级（`tenant_id`）、表级（`<table>_<tenant>`）、schema 级；无租户上下文直接报错，
  显式使用 `DataScope.runAsTenant(...)` / `DataScope.runAsSystem(reason, ...)`。
- 逻辑删除自动过滤，`withDeleted()` 查询已删除数据（仍受租户限制）。

### 🦖 dino-spring-auth

### 🦖 dino-spring-core
## 🚀 快速开始

[详细开发文档](https://dinodev.cn/dino-spring/)https://dinodev.cn/dino-spring/

java spring项目maven pom.xml配置如下：
```xml
<project>
  <parent>
    <groupId>cn.dinodev</groupId>
    <artifactId>dinodev-spring-boot-starter-parent</artifactId>
    <version>4.2.1.4</version>
  </parent>
  <groupId>your group id</groupId>
  <artifactId>your artifact id</artifactId>

  <dependencies>
    <dependency>
      <groupId>cn.dinodev</groupId>
      <artifactId>dinodev-spring-core</artifactId>
      <version>${dino-spring.version}</version>
    </dependency>
  <dependencies>
</project>
```
## 📝 升级说明

### 4.2.1.4

- **业务异常日志**：`BusinessException.toString()` 输出错误信息（`类名(code=编码): 信息`），此前只有编码；附加数据 `data` 不再输出，避免敏感内容写入日志。

### 4.2.1.3

- **插入空值列**：新增 `dino.spring.data.insert-null-columns`（默认 false，省略空值列，由数据库默认值填充）。从 3.x 迁移、需要保持原来显式写入 NULL 的行为时设为 true。
- **读取空值列**：`findById` 与原生 SQL 读取实体时，值为 NULL 的列保留字段声明的默认值（与 Spring Data 一致），4.2.1.2 会覆盖为 null；构建器查询（`list` / `findFirst` 等）与 VO 不变，仍返回 null。
- **框架自带的表由应用定义实体（不兼容）**：`TokenEntity`、`RoleEntity`、`UserRoleEntity`、`PermissionEntity`、`ScopeEntity`、`TaskEntity`、`DictionaryEntity`、`DictItemEntity`、`AuditLogEntity`、`LayoutEntity`、`PageEntity`、`WalletEntity`、`WalletBillEntity` 改为抽象基类 `XxxEntityBase`，`Configuration` 改名为 `ConfigurationEntityBase`，均不再自带租户。应用用到哪个模块就定义对应的实体，仓库与服务自动绑定，无需再写；是否分租户由实体决定：

  ```java
  // 所有数据共用
  @Table(name = "iam_role")
  public class RoleEntity extends RoleEntityBase {}

  // 按租户隔离
  @Data
  @EqualsAndHashCode(callSuper = true)
  @Table(name = "iam_role")
  public class RoleEntity extends RoleEntityBase implements TenantRowEntity {
    private String tenantId;
  }
  ```

  实体必须带 `@Table`，并放在 `@EnableDinoDataJdbc` 的扫描范围内；使用框架登录至少要定义 token 实体（继承 `TokenEntityBase`）。同一基类有多个具体实体时启动失败；没有定义时对应的仓库一经调用就抛异常并提示缺少的基类。同一应用中可以部分实体分租户、部分不分。没有定义实体的表不再登记为租户表，原生 SQL 引用它时不会被拦截，应用用到的租户表都要定义实体。升级方法：多租户应用按第二种写法补齐用到的实体；`tenant_id` 列不允许为空、又不分租户的历史表，把该列作为普通字段保留并给默认值。
- **登录只保留一套接口（不兼容）**：删除 `modules.login.tenanted` 包（`LoginByMobileTenanted` 等），改用同名的非租户版本，挂在 `/{tenant_id}/...` 路径下即可；租户取自请求路径，写入 token 与 `LoginAuth.currentTenant`。`findUserByMobile` / `findUserByLoginName` 不再传租户。`UserType.isTenantUser()` 为 true 的用户登录时没有租户会返回“租户不存在”，不分租户的应用应让自己的 `UserType` 返回 false。用户自身的租户非空且与路径中的租户不同时拒绝登录，用户可属于多个租户时覆盖 `loginTenant(user)`；查询用户的实现必须只返回当前租户的用户。原来在租户路径下使用非租户版登录的用户，升级后需要重新登录一次。
- **dino-sql-builder 4.2（不兼容）**：`eq/ne(col, null)` 不再查询空值，改为不匹配任何行；查询空值用 `isNull` / `eqOrIsNull`，`xxxOrNone` 已删除。派生查询（`findByXxx(null)`）仍查询空值，与 Spring Data 一致。
- **去掉多余的 `tenantId` 参数（不兼容）**：`IamService`、`WalletService`、`UserRoleRepository`、`UserRepositoryBase`、`ConfigurationRepository`、`PageRepository` 及对应的控制器基类不再接收租户，统一取当前作用域；需要指定租户时在外层用 `DataScope.runAsTenant(...)`。原来固定使用请求中的租户，会覆盖外层指定的作用域。`IamService.getUserRoles` 不再在租户为空时跨租户查询，需要时显式使用 `runAsSystem`。`ConfigurationService`、`PageService` 的方法签名不变，但同样改为取当前作用域。“查找后写入”的方法（保存与删除配置、授予角色、创建钱包、保存页面）在 `runAsSystem` 中会抛 `MissingTenantException`，避免改到其他租户的数据。
- **主键为 null**：`findById` 等抛 `IllegalArgumentException`（返回参数错误），4.2.1.2 为 `NullPointerException`。
- **更新时间**：`ServiceBase.save` / `saveBatch` / `saveOrUpdate` 新增记录时也会刷新 `updateAt`（4.2.1.2 只在为空时赋值，由其他实体复制而来的记录会带入旧时间）；需要保留原值时直接调用仓库的 `insert` / `insertAll`。

### 4.2.1.2（相对 4.2.1.1，含不兼容变更）

- **保存语义**：`save` / `saveBatch` 主键为空时插入、否则只更新，没有匹配记录时抛 `IncorrectUpdateSemanticsDataAccessException`；原来的 upsert 行为改用 `saveOrUpdate` / `saveOrUpdateBatch`。`updateById` / `updateBatchById` 同样在没有匹配记录时抛异常。
- **主键生成**：`@GeneratedValue` 的 String / UUID 主键在插入时为空（null 或空字符串）会自动生成 UUIDv7（时间有序，`IdGenerator` Bean，可替换，`IdGenerator.randomUuid()` 可恢复 v4）；声明 `@GeneratedValue(strategy = IDENTITY)` 则由数据库 DEFAULT 生成并回写。
- **原生 SQL**：新增 `@NativeQuery` 注解方法；`nativeQuery` 等入口在 SQL 引用了任何租户表时要求 `DataScope.runAsSystem`；新增 `NativeParams`。
- **查询**：`findOne` / `queryOne` / `getOne` 改为严格唯一，多于一条抛 `IncorrectResultSizeDataAccessException`（与派生查询、`nativeQueryOne` 一致）；原“取第一条”的语义改用新增的 `findFirst` / `queryFirst` / `getFirst`（只读取一行）。`getOne` / `getFirst` 无结果返回 null。
- **租户隔离**：
  - 仓库构建器通过 JOIN / FROM / 子查询引入的租户表必须各自受限，否则抛 `IllegalStateException`：行级租户表需要 `别名.tenant_id = 当前租户`（或与已受限表的 `tenant_id` 相等），表级 / schema 级必须是当前租户的物理表。推荐连接子查询 `selectFrom(Other.class, null)`；确需跨租户时用 `DataScope.runAsSystem`。
  - 租户用户访问其他租户的 `/{tenant_id}/...` 路径返回无权限；`AuthSession` 新增 `getBoundTenantId()`（默认 null，不限制）。
- **Token**：新签发的 token / refresh token 改为 256 位随机值，已签发的继续有效。`dino.spring.module.login.token.store-hashed=true` 时以 SHA-256 摘要入库（默认 false），已有明文在下次校验时转换，有效期不变；开启前须满足：所有节点已升级，且直接按 `token` 列查询的代码已改用 `TokenService.findByToken`。
- **异常响应**：未单独处理的异常（如 `IllegalStateException`）、请求体格式错误、缺少参数等，原来返回空内容，现在统一返回 `Response`，HTTP 状态为 200，由 `code` 区分（系统异常 5000、参数错误 4000）；地址不存在仍为 404。接口预先设置的状态码不会被覆盖。应用自己的 `@ControllerAdvice` 需标注 `@Order`（小于 `LOWEST_PRECEDENCE`）才能先于兜底处理器生效。
- **用户禁用**：状态不是 `ok` 的用户，已签发的 token 立即失效（按未登录返回 602），也不能再刷新。`UserService.getUserById` 返回的对象必须带有 `status`。
- **撤销角色**：`revokeRoles` / `removeUserRoles` 传空列表时不再删除全部角色；需要全部删除时用 `revokeUserRoles` / `removeAllUserRoles`。
- **配置服务**：`ConfigurationService` 按 `scopeValue` 区分用户级、页面级配置（原来会互相覆盖）；系统级、租户级忽略 `scopeValue`；继承时不采用指定了 `scopeValue` 的页面级配置。
- **本地存储**：`LocalOssService` 自动创建父目录；桶名或对象名越出存储目录时抛 `IOException`。
- **OpenAPI 文档**：不再读取 `spring.application.description`，可从配置中删除；`spring.application.version` 改为可选。需要自定义标题、说明时声明 `Info` Bean。
- **密码**：历史哈希（HMAC-SHA1）继续可用；新增加盐慢哈希 `PasswordHashes.encode`。所有节点升级后，覆盖 `UserService.upgradePasswordHash` 即可在用户登录时逐步升级。
- **权限**：`CrudControllerBase` 的 `status` 接口把逻辑删除实体设为 `deleted` 时按 `dels` 处理，除 `:execute` 外还需要 `:delete` 权限；`@CheckPermission` 不再要求 `@CheckResource`；未登录一律拒绝；`@CheckIgnore` 可同时忽略多种检查。
- **短信验证码**：同一手机号默认 60 秒内只能发送一次（`dino.spring.module.sms.captcha.send-interval`，0 为不限制），错误 5 次失效（`max-attempts`），验证成功后立即失效。
- **构造注入**：框架内的 Bean 全部由字段注入改为构造注入。继承 `SmsServiceBase`、`TokenService`、`WebMvcConfig` 等框架类，或自行 `new DinoAuthSessionResolver(...)` / `new TenantSupportInterceptor(...)` 的代码，需要改为传入依赖。
- **其他修复**：`Versioned` 实体插入时版本为空则置 0；异步任务在事务提交后才启动；`DictionaryService` 的字典树新增 / 更新与属性绑定已实现；钱包账单写入失败时回滚余额，不再重试。
- **HTTP**：移除 `RestTemplate` Bean，改用 Spring Boot 的 `RestClient.Builder`。
- **Jackson**：`ValueCodec` 构造参数、`ScopeRule.toJson` 参数由 `ObjectMapper` 改为 `JsonMapper`。
- **依赖**：父 POM 不再声明由 Spring Boot 管理的版本（lombok、javadoc 插件、configuration-processor）；druid 改为 `druid-spring-boot-4-starter`；redisson 4.9.0、openhtmltopdf 改为 `io.github.openhtmltopdf` 1.3.2、jave 4.2.0、阿里云短信 5.1.0、腾讯云短信 3.2.72，新增 okhttp 4.12.1 管理；dino-sql-builder 4.1。

## 📄 License

dino-spring is an open source software licensed as [Apache-2.0](./LICENSE).

## 🫶 Citation
If you find our work useful for your research, please consider citing the paper:

```bibtex
@misc{Dino-spring,
  author = {Cody Lu},
  title = {Dino-spring},
  year = {2023},
  publisher = {GitHub},
  journal = {GitHub Repository},
  howpublished = {\url{https://github.com/dino-proj/dino-spring}}
}