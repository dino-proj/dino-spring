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
- **HTTP 客户端:** 框架不再提供 `RestTemplate` Bean（Spring 7.1 起废弃）；使用 `spring-boot-starter-restclient` 的 `RestClient.Builder`，超时用 `spring.http.clients.connect-timeout / read-timeout` 配置；从 RestTemplate 迁移可用行为一致的 `RestTemplateStyleClient`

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
    <version>4.2.1.1</version>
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