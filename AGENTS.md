# AGENTS.md — dino-spring

Guide for AI agents and contributors working in this repository. Talk to the maintainer in Chinese; code comments and Javadoc are in Chinese.

## 1. 项目概览

多租户 Spring Boot 框架（Java 25，Spring Boot 4.2.x / Spring Framework 7.1，Jackson 3），数据层基于 [dino-sql-builder](../dino-sql-builder)（4.2）+ Spring JDBC，**不依赖 Spring Data**（Redis 除外）。

| 模块 | 职责 |
|---|---|
| `dino-spring-boot-starter-parent/` | 父 POM：依赖版本、PMD、编译配置 |
| `dino-spring-pmd/` | PMD 规则集 `rulesets/java/dino.spring-all.xml` |
| `dino-spring-commons/` | 上下文（`DinoContext`、`ContextHelper`）、响应（`Response`、`PageResponse`、`Status`）、分页（`page.Page/PageRequest/Sort`）、投影（`projection.InterfaceProjections`）、工具类 |
| `dino-spring-data/` | 数据层：`repository/`（`DinoRepository`）、`scope/`（`DataScope`）、`meta/`（`EntityMeta`）、`jdbc/`（`ValueCodec`、`RowMappers`）、`domain/`（实体基类与租户标记） |
| `dino-spring-auth/` | 认证与权限注解（`@CheckPermission` 等） |
| `dino-spring-core/` | 业务模块：`sys/`（租户、用户、token、配置、字典…）、`modules/`（iam、login、wallet、task…）、`controller/`（ControllerBase 接口） |

## 2. 构建与测试

**没有根 POM**，按依赖顺序逐个模块构建：`commons → data → auth → core`。

```bash
cd dino-spring-commons && mvn -B -o -q install -DskipTests
cd dino-spring-data    && mvn -B -o install        # 含 H2 隔离测试
cd dino-spring-auth    && mvn -B -o -q install -DskipTests
cd dino-spring-core    && mvn -B -o install        # 含仓库/实体冒烟测试
```

- 依赖 sql-builder 的改动：先在 `../dino-sql-builder` 执行 `mvn -B clean install`。
- **`install` 时 PMD 检查违规即构建失败**（仅 `compile` 通过不代表能 install）。常见规则：变量名至少 2 个字符；公开类/方法需要 Javadoc；不允许接口常量、空的抽象类方法、方法级 `synchronized`。违规详情见 `target/pmd.xml`。
- 增量编译可能掩盖错误，改动 API 后用 `mvn clean compile`。
- `-o` 离线模式下若缺少 surefire 的 JUnit provider，先去掉 `-o` 跑一次。
- 需要 JDK 25：`export JAVA_HOME=$(/usr/libexec/java_home -v 25)`；改了 parent 或 PMD 规则，先 install `dino-spring-pmd` 与 `dino-spring-boot-starter-parent`。

## 3. 数据访问（必须遵守）

### 仓库
- 仓库是接口：`interface XxxRepository extends DinoRepository<XxxEntity, K>`；带泛型的中间接口加 `@NoRepositoryBean`。
- 简单查询可声明为**派生查询**（Spring Data 风格，见 `repository/query/DerivedQuery`）：`find/get/query/read/search/count/exists/deleteBy…`，`And/Or`、`Is/Not/LessThan/GreaterThan/Between/In/NotIn/IsNull/Like/StartingWith/Containing/True/False`、`OrderBy…Asc|Desc`、`First/Top N`、`Distinct`，参数可带 `PageRequest`/`Sort`/`Class<R>`。返回实体查全部列，返回接口/DTO 只查对应列，`Class<R>` 动态投影。方法名、参数、返回类型不合法时启动即报错。
- 派生查询的 LIKE 类条件遇 null/空白抛异常（不忽略）；`deleteBy` 遵循逻辑删除；单值返回多于一条抛 `IncorrectResultSizeDataAccessException`。
- 复杂查询写成 **default 方法**；**不支持 `@Query`**。构建器难以表达的 SQL（CTE、LATERAL、DISTINCT ON 等）：静态 SQL 优先用抽象方法上的 `@NativeQuery("... :name ...")`（参数按同名方法参数绑定，null 按声明类型绑定，启动时校验占位符；返回 List/Optional/单值，修改语句返回影响行数，带 RETURNING 的按查询返回；结果类型可为实体、接口投影、DTO、record 或简单类型）；动态 SQL 用受限的 `nativeQuery/nativeQueryOne/nativeUpdate(sql, Map params, ...)`：命名参数、集合自动展开、`SqlParameterValue` 原样绑定（参数用 `NativeParams.of(...)` 构造，带类型的 null 用 `NativeParams.typed(v, Type.class)`），不追加逻辑删除条件，仓库实体为租户实体、或 SQL 中引用了任何租户表（按表名识别，忽略字面量与注释）时，只能在 `DataScope.runAsSystem` 中执行。
- 唯一执行路径：`select()/select(alias)/selectFrom(Entity.class, alias)/update()/insert()/hardDelete()` 返回**已施加作用域**的构建器 → `list/findOne/findFirst/queryList/queryOne/queryFirst/page/count/exists/execute` 执行。`findOne/queryOne/getOne` 要求唯一（多于一条抛 `IncorrectResultSizeDataAccessException`），只取第一条用 `findFirst/queryFirst/getFirst`。
- 自行 `XxxSqlBuilder.create(...)` 的构建器只能在 `DataScope.runAsSystem(...)` 中执行。
- 用 `column("propertyOrColumn")` 获取带引号的列名，未知名称直接抛异常。

```java
public interface WalletRepository extends DinoRepository<WalletEntityBase, Long> {
  default Optional<WalletEntityBase> findByOwnerId(String ownerId, String walletType) {
    return findFirst(select().eq(column("owner_id"), ownerId).eq(column("type"), walletType));
  }
}
```

### 作用域（fail closed）
- 行级租户 `TenantRowEntity`：读/改/删自动 `scopeEq(tenant_id)`（`OR` 无法绕过），插入强制写入当前租户；禁止在 UPDATE 中改租户列、禁止会覆盖已有行的 upsert。
- 表级 `TenantTableEntity` → `<table>_<tenantId>`；schema 级 `TenantSchemaEntity` → `"<tenantId>"."<table>"`；租户 ID 必须匹配 `[A-Za-z0-9_]{1,48}`，命名策略可通过 `TenantNaming` Bean 替换。
- 逻辑删除 `LogicalDelete`：读/改追加 `status <> 'deleted'`，`deleteById/deleteWhere` 改为更新状态；`withDeleted()` 可查已删除数据，租户隔离不变。
- 租户来源：请求中 `TenantSupportInterceptor` 从 `/{tenant_id}` 写入 `DinoContext`；没有租户时访问租户实体抛 `MissingTenantException`。
- 显式切换：`DataScope.runAsTenant(tenantId, ...)`；跨租户：`DataScope.runAsSystem("原因", ...)`（行级租户不过滤，插入保留实体自带租户）；异步：`DataScope.wrap(...)`，已注册 `TaskDecorator`。
- **不要**在业务代码里手写 `eq("tenant_id", ...)` 代替作用域；需要按参数指定租户时用 `runAsTenant`。
- JOIN / FROM / 子查询引入的其他租户表也要受限（`ScopedSqlGuard` 在执行前扫描渲染后的 SQL，未受限即抛异常）：优先连接 `selectFrom(Other.class, null)` 子查询；同租户的表关联可在 ON 中写 `o.tenant_id = t.tenant_id`（这是手写 `tenant_id` 的唯一例外）。条件写在 `OR` 中、或外连接 ON 中约束保留侧的表均无效。
- 链式 API 的 `eq/ne/gt…(col, null)` 不匹配任何行；查询空值用 `isNull`，值可能为 null 且要匹配空值用 `eqOrIsNull`，忽略条件用 `eqIfNotNull`。派生查询的 null 参数查询空值。
- 注意链式 API 与派生查询的空集合语义：`in(col, 空集合)` 为恒假 `1 = 0`；"为空表示不过滤"的场景用 `inIfNotEmpty`。

### 框架自带的表
- 框架只提供抽象的 `XxxEntityBase`（token、角色、任务、字典、钱包等），具体实体由应用定义；是否分租户只取决于应用的实体是否实现 `TenantRowEntity`。仓库以基类声明（`DinoRepository<RoleEntityBase, Long>`），`DinoRepositoryRegistrar` 启动时绑定应用中唯一的具体实体。
- 框架代码不要 `new` 具体实体，用 `newEntity()`；设置租户用 `TenantRowEntity.assign(entity, tenantId)`；“查找后写入”的方法先调用 `requireTenant()`，防止在系统作用域中命中其他租户的数据；仓库与服务方法不接收 `tenantId` 参数，租户只取自当前作用域（例外：登录凭据中的租户、按租户密钥验签、租户自身的查询）。基类上不要加 `@Table`。
- 新增框架实体时在 `TenantEntities`（测试）补充分租户的定义；不分租户的场景在 `UntenantedAppTest` 覆盖。

### 实体映射
- 元数据来自 jakarta.persistence 注解：`@Table(name)`、`@Column(name, insertable, updatable, columnDefinition)`、`@Id`、`@Transient`、`@Convert`。
- 非简单类型或 `columnDefinition` 以 `json` 开头的列按 JSON 存取（PostgreSQL 绑定为 `PGobject`，其他数据库为字符串）。
- 注册了 `T → String` 的 `GenericConverter` Bean 的类型（如 `Scope`、`UserType`）按转换器存取，不按 `name()`。
- 列名不要手写引号或 `[...]`，由方言统一加引号。
- 审计字段（`createAt/updateAt/createBy/updateBy`）与租户由仓库在 `insert/update` 时自动填充。`ServiceBase.save*` 总是刷新 `updateAt`，仓库 `insert` 只在为空时填充。插入时省略空值列（使用数据库默认值），`dino.spring.data.insert-null-columns=true` 时显式写入 NULL。
- `Versioned` 实体：`update(entity)` 冲突抛 `OptimisticLockingFailureException`；`updateByIdWithVersion` 返回 false。
- 保存语义（与原 Spring Data 一致）：`save` / `saveBatch` 主键为空时插入、否则更新，`updateById` / `updateBatchById` 只更新，没有匹配记录时均抛 `IncorrectUpdateSemanticsDataAccessException`；主键由业务指定且可能不存在时用 `saveOrUpdate` / `saveOrUpdateBatch`（upsert）或 `insert`。`beforeSaveEntity` / `beforeUpdateEntity` 钩子每个实体只调用一次。
- 主键生成：`@GeneratedValue`（AUTO / UUID）且类型为 String / UUID 的主键在插入时为空（null 或空字符串）则由 `IdGenerator` Bean 生成（默认 UUIDv7，按时间有序，可替换）；`@GeneratedValue(strategy = IDENTITY)` 的主键交给数据库生成（列需有 DEFAULT/自增，空字符串视为未指定）并回写；数值主键由数据库自增。业务代码不要再手写 `setId(UUID.randomUUID()...)`。

### SQL 构建（dino-sql-builder 4.2）
- 列名/表名/别名参数按标识符校验，任意表达式只能用 `xxxRaw`（`whereRaw`、`columnRaw/columnRawAs`、`leftJoinRaw`、`groupByRaw`、`havingRaw`、`orderByRaw`、`setRaw(col, expr, params)`）。Raw 方法只能传可信字符串，值一律用 `?` 绑定。
- JSON 写入用 `setJsonb(col, json)` / `update().jsonb(col, ops -> ops.setPath(...))`，JSON 查询条件用 `jsonContains` / `jsonContainsAny(IfNotEmpty)`，不要手写 `?::jsonb`、`@>`。
- 链式条件一律 AND；OR 只能写在分组里：`anyOf(g -> g.eq(a, 1).like(b, kw))` 生成 `(a = ? OR b LIKE ?)`，`allOf` 生成 AND 分组，可嵌套；HAVING 用 `havingAnyOf/havingAllOf`。分组内不能用 `scope*`。
- 外部排序字段通过 `PageRequest`/`Sort` 传入，仓库会映射为列名并校验。

## 4. 代码组织约定

- 同一功能的 Entity / Vo / Service / Repository / ControllerBase 放在同一包；实现类仅在需要时放 `impl/`。
- 命名：`*Entity`（继承 `EntityBase<K>` 或 `TenantRowEntityBase<K>`）、`*Vo`、`*Service`、`*Repository`、`*ControllerBase`（接口 + default 方法实现端点）。
- Controller 只有一套（`CrudControllerBase`、`ListControllerBase`、`ExistsControllerBase`、`CategoryControllerBase`）；租户接口挂在 `/{tenant_id}/...` 路径下即可，OpenAPI 的 `tenant_id` 参数自动补充，数据隔离由作用域保证。
- 依赖一律构造注入：`@RequiredArgsConstructor` + `private final`；参数需要 `@Lazy` / `@Qualifier` / `@Nullable` 时写显式构造函数（Lombok 默认不把这些注解复制到参数上）。不要用 `@Autowired` 字段。
- 分页使用 `cn.dinodev.spring.commons.page.*`，不要引入 `org.springframework.data.domain.*`。
- 文件头：`// Copyright 2024 dinosdev.cn.` + `// SPDX-License-Identifier: Apache-2.0`；2 空格缩进；公开 API 写中文 Javadoc。

## 5. 运行时约定（Boot 4 / Jackson 3 / 虚拟线程）

- JSON 只用 Jackson 3（`tools.jackson.*`；注解仍是 `com.fasterxml.jackson.annotation`）。框架提供唯一的 `JsonMapper` Bean（`DinoDataAutoConfiguration`，SNAKE_CASE、`Date` 输出毫秒时间戳、忽略未知属性、基本类型允许 null、`@JsonDiscriminator`），基于 Boot 的 `JsonMapper.Builder`，`spring.jackson.*` 仍生效；MVC 的 JSON 转换器由 `WebMvcConfig` 显式使用该 Bean。
- Jackson 3 的 mapper 不可变、异常为非受检 `JacksonException`：需要变体用 `mapper.rebuild()...build()` 并缓存，不要每次请求复制；原来 `catch (IOException)` 处理解析失败的地方要改为捕获 `JacksonException`。
- Lombok `@Jacksonized` 依赖根目录 `lombok.config` 的 `lombok.jacksonized.jacksonVersion += 3`，下游项目也需要同样配置。
- 上下文（租户/用户/作用域）是普通 `ThreadLocal`，**不继承**到新线程；异步统一经 `TaskDecorator`（`ContextPropagation::wrap`）或手动 `DataScope.wrap(...)`。新增线程本地状态时在 `ContextPropagation` 注册 Propagator。
- HTTP 调用用 `RestClient`（`RestTemplate` 已废弃，框架不再提供其 Bean）。注意 Boot 自动配置的 `RestClient.Builder` 使用框架的 SNAKE_CASE `JsonMapper`；调用第三方接口需要默认（驼峰）JSON 时用 `RestClient.builder()` 自行构建。
- 支持 `spring.threads.virtual.enabled=true`（JDK 25 已无 `synchronized` pinning）；并发上限由 Hikari 连接池决定。框架代码不要用方法级 `synchronized` 保护 IO，不要自建线程池绕过 `TaskDecorator`。
- 空值注解用 JSpecify（`org.jspecify.annotations`），不要用已废弃的 `org.springframework.lang.*`。
- 框架默认配置放在 `DinoDefaultPropertiesEnvironmentPostProcessor`（优先级最低，应用可覆盖），不要写进下游项目的 yml。
- 异常统一返回 `Response`，由 `code` 区分，不修改 HTTP 状态码（回调类接口会预先设置 500 以触发对方重试）。`Exception` 兜底只能放在 `FallbackExceptionHandler`，不要加进 `GlobalExceptionHandler`，否则 Spring 不再按 cause 匹配，被包装的业务异常会丢失 code。
- MVC 参数校验复用 Boot 的 `defaultValidator`（`WebMvcConfig.getValidator`），校验定制用 `ValidationConfigurationCustomizer`；可选依赖的条件注解用 `@ConditionalOnClass(name = "...")`，不要引用类字面量。

## 6. 认证

- 登录接口只有一套（`LoginByMobile`、`LoginByUserName`、`LoginByRefreshtoken`），租户取自请求上下文（`LoginUtils.loginTenant`），不要再为租户单独写一版。用户与路径租户的一致性在 `loginTenant(user)` 中校验。
- token 解析在 `dino-spring-core` 的 `security/DinoAuthSessionResolver`：优先 `Authorization: Bearer <princ>;<token>`，其次自定义头部（`dino.spring.security.auth-header-name`，默认 `D-auth-token`）；`bearer-enabled: false` 可关闭 Bearer。
- 租户用户的会话绑定租户（`AuthSession.getBoundTenantId()`），由 `TenantSupportInterceptor` 与路径中的 `tenant_id` 比对。
- token 入库有明文与 `sha256:` 摘要两种格式（`TokenSecrets`），密码有历史 HMAC-SHA1 与 `pbkdf2-sha256$` 两种（`PasswordHashes`）：必须同时兼容，带前缀的值不能与请求中的值直接比较；按 token 查询用 `TokenService.findByToken`，不要直接 `eq("token", ...)`。新格式默认不写入（滚动发布时旧节点不识别）。
- 状态不是 `ok` 的用户，会话解析返回 null（602，客户端据此回到登录页），刷新 token 返回 601。
- 控制器内自调用不经过权限切面，需要校验时用 `ControllerProxies.of(this)`。
- 响应加密（`dino.spring.response.encrypt`）默认关闭，开启时必须配置 16/24/32 字节的 `aes-key`。

## 7. 测试约定

- 数据层隔离测试：`dino-spring-data/src/test`，H2（`MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`），方言固定为 `PostgreSQLDialect`，表结构在 `dino-data-test.sql`。
- 涉及租户、逻辑删除、执行路径的改动，必须在 `DataScopeIsolationTest` 补充会失败的用例（跨租户读/改/删、无上下文、OR 绕过、JOIN 引入、withDeleted）。
- `dino-spring-core` 的 `RepositoryWiringTest` 保证所有仓库可生成代理（含派生查询解析）、所有实体可解析元数据；新增仓库/实体后必须通过。
- 真实数据库测试按环境变量启用，未设置时跳过：
  - `DINO_IT_PG_URL` / `DINO_IT_PG_PASSWORD`：dino-spring-data 的全部数据层测试改用 PostgreSQL（`dino-data-test-pg.sql`），dino-spring-core 运行 `CorePostgresIntegrationTest`（按实体元数据建表，会先 `DROP` 同名表，只能指向一次性的数据库）。
  - `DINO_IT_MINIO_URL`（可选 `DINO_IT_MINIO_ACCESS_KEY` / `DINO_IT_MINIO_SECRET_KEY`）：dino-spring-core 的 `MinioOssServiceIntegrationTest`，任意 S3 兼容服务均可（如 RustFS）。
  - sql-builder 的 `DatabaseExecutionTest` 另支持 `DINO_IT_MYSQL_URL`、`DINO_IT_MARIADB_URL`。

## 8. 代理工作守则

- 改动聚焦，不顺手大规模格式化。
- 不要绕过作用域：新增的执行入口必须经过 `ScopedBuilders.requireScoped`。
- 不要重新引入 Spring Data JDBC/Relational/Commons。
- 4.0 / 当前版本尚未发布，允许破坏性改动，但需同步更新 README 与本文件。
