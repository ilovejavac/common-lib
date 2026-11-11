# common-data 模块结构与核心行为

本文以当前源代码为准，整理 JPA、Mongo、Search 的职责与兼容边界。业务侧继续使用原有 `BaseRepository`、`DslQuery` 和查询构建器，无需迁移调用方式。

## JPA：从入口看执行链

```mermaid
flowchart TD
    API[BaseRepository / QueryBuilder] --> Impl[BaseRepositoryImpl]
    Impl --> Read[QueryReadSupport / PageQuerySupport]
    Impl --> Write[RepositoryWritePluginChain]
    Write --> Batch[JpaBatchWriteSupport]
    Impl --> Delete[CascadeSoftDeleteSupport]
    API --> Update[UpdateBuilder]
    API --> Physical[PhysicalDeleteRepository / PhysicalDeleteSupport]
    Read --> Predicate[RepositoryPredicateSupport]
    Update --> Predicate
    Delete --> Predicate
    Physical --> Predicate
    Predicate --> DSL[PredicateAssembler / ExpressionBuilder / SubQueryBuilder]
    Predicate --> Scope[QueryPluginChain]
    Read --> DB[(数据库)]
    Batch --> DB
    Delete --> DB
    Update --> DB
    Physical --> DB
```

| 位置 | 职责 |
| --- | --- |
| `entity/BaseRepository*`、`QueryBuilder`、`QueryContext` | 对外入口、Spring Data 适配、查询状态与委托 |
| `entity/query` | 条件组装、列表边界、分页窗口计数与兼容回退 |
| `entity/dsl` | 字段路径、逻辑表达式、关联和子查询的 QueryDSL 转换 |
| `entity/write` | 自定义写插件，以及默认 JPA 分组保存 |
| `entity/delete` | SQL 软删除、关联遍历和物理删除 |
| `entity/UpdateBuilder`、`RepositoryTransactionSupport` | 局部 SQL 更新与仓储对应的数据源事务 |
| `config`、`multiple` | 仓储扫描、单/多数据源注册、方言、连接池与慢查询配置 |
| `entity/encrypt`、`entity/type`、`BaseEntityListener` | 加密、类型转换及实体审计字段 |

### 查询

1. `DslQueryFieldResolver` 合并 DSL 自身和外部条件，JPA 保持 **自身覆盖外部**。
2. `PredicateAssembler` 生成业务谓词；逻辑分组、范围合并、关联与子查询按原规则处理。
3. `RepositoryPredicateSupport` 添加 `QueryPluginChain` 的作用域条件和删除过滤。
4. 查询执行、更新/删除的安全检查复用同一份业务谓词。权限条件和 `deleted` 条件不能充当业务条件，避免绕过批量写保护和无条件列表上限。

默认读取 `deleted = 0`；`withDeleted()` 包含全部，`onlyDeleted()` 只看 `deleted > 0`。`loads` 无有效业务条件时最多返回 10240 条；有有效条件且未指定 `limit` 时返回所有匹配数据。`page(null)` 默认 512 条；传入 DSL 时继续使用其分页规则。窗口计数优先，空页或数据库不支持时使用原计数回退。

`lockForUpdate()` / `lockForShare()` 保持原用法，分页和流查询拒绝锁。流查询需要在事务内消费并关闭。

### 批量保存

`saveAll(Iterable)` 先解析写插件，匹配插件时仍由插件接管整份输入。默认路径单次遍历输入：新实体 `persist`，已有实体 `merge`，每批 `flush` 后只 `detach` 本批实体，尾批同样执行。结果仍按输入顺序返回 merge/persist 后的实体；批次失败由整个仓储事务回滚。

批大小读取 `hibernate.jdbc.batch_size`：缺失或无效时 128，非正数按 1；模块 `application-data.yaml` 的默认配置也为 128。不能改成每批 `clear()`，否则会把调用者事务中其他受管实体一起分离。

### 软删除与物理删除

软删除保持数据库侧更新：

```sql
UPDATE entity_table
SET deleted = id, updated_at = ?, modifier_id = ?
WHERE deleted = 0 AND <作用域条件> AND <业务条件>;
```

`deleted` 是删除标识，不是时间戳：活动值为 0，删除值为实体自身 id。使用 id 能保留包含删除标识的唯一约束语义。

`delete(entity)` 优先使用 id，其次 bizId；没有标识时不执行。`delete(query, expressions)` 拒绝空业务条件。级联关系通过子查询关联，保持**孙节点 → 子节点 → 根节点**的 SQL 更新顺序，删除本身不加载实体、不触发实体 remove/update 回调，返回根节点影响行数。整次删除在 SQL 前显式 flush 一次（包括 COMMIT flush 模式），SQL 阶段抑制重复自动脏检查，结束时恢复调用者原有模式。任意节点有变更时最后 clear，防止旧实体状态覆盖更新结果。

`physicalDelete()` 保留单独语义：包含已软删除数据，条件为空时允许清空；按 1024 个 id 分组，查询删除使用 id 游标；有级联时使用 JPA remove 保留物理级联，没有级联时执行批量 DELETE。不能将软删除的限制或机制直接套用到物理删除。

### 更新、事务与扩展

更新用法保持 `repository.update().set(Entity::getField, value).where(query, expressions).execute()`，`set(..., null)` 跳过，必须存在赋值和业务条件。更新继续附带活动数据过滤、作用域、审计字段和加密处理。

写入操作绑定仓储所属 EntityManagerFactory。更新构建器与查询删除共用事务入口：正确的数据源事务可复用；无事务时创建该仓储的事务（包含已绑定但尚未开启事务的 EntityManager）；其他数据源事务不能误当作当前仓储事务。判断直接读取绑定的 EntityManager，避免共享代理在检查过程中自动加入事务。

查询插件与写插件分别负责作用域和存储适配。tenant 模块的租户和创建者插件保持 AND 组合，超级管理员仍按原规则跳过。多数据源的扫描、Bean 命名和方言选择保持原样。

## Mongo / Search 的一致性与差异

三模块统一为“仓储入口 → 查询支持 / 批量执行 → 后端 API”的结构，避免入口同时承担重复解析、反射和分组循环。共同保持 DSL、排序白名单、聚合误用检查、条件删除保护、输入和结果顺序等原有规则。

| 行为 | JPA | Mongo | Search |
| --- | --- | --- | --- |
| 查询支持 | `RepositoryPredicateSupport` / `QueryReadSupport` | `RepositoryQuerySupport` | `RepositoryQuerySupport` |
| 批次 | JDBC 配置，默认 128 | 256 | 256 |
| 写入方式 | persist / merge，插件可接管 | 新实体分组 insert；已有实体 save | OpenSearch bulk，保留生命周期 hooks 与 refresh |
| 删除方式 | `deleted = id` 的 SQL UPDATE | `deletedAt` 时间戳；保留版本控制与回调 | 物理 delete / bulk delete / delete_by_query |
| 默认删除过滤 | `deleted = 0` | `deletedAt = null` | 不自动追加删除过滤 |
| `page(null)` | 512 条 | 128 条 | 128 条 |
| 默认 `loads` | 无条件上限 10240；有条件不限 | 不限 | 10000 条 |
| 外部 DSL 冲突 | 自身覆盖外部 | 外部覆盖自身 | 外部覆盖自身 |
| 失败边界 | 当前仓储事务回滚 | 保持 Mongo 原有事务/写入语义 | 批次失败即停；已完成请求不会自动回滚 |

Mongo 软删除只保留一份待保存列表，去掉删除入口额外的完整输入副本；完成删除标记后一次委托原有 `saveAll`，保留版本、回调和重复引用的处理边界。`saveAll` 仍对新实体自动分组。Mongo 查询 API 自身可能返回已物化列表，此改动不把它改成数据库游标。实体类型解析使用缓存，并支持间接泛型仓储。

Mongo 混合新旧实体保存的返回值仍保持原有完成顺序：缓冲的新实体可能晚于逐个保存的旧实体返回，不保证严格输入顺序。

Search 批量写入、删除和 mget 读取按 256 条执行；mget 单次遍历输入，首批可在完整输入消费前发出。实体删除只准备一份 id 列表，并在发请求前完成输入检查，保留非法实体导致零删除的原有行为。后续批次请求失败停止执行，保留已有异常语义。

## 本次验证重点

- JPA：分组边界、尾批、单次 Iterable、merge 返回值、无关受管实体、事务回滚；SQL 软删除不加载实体；级联顺序、COMMIT flush 模式、作用域和多数据源事务；DSL 每次操作只解析一次。
- Mongo：新旧实体混合保存、256 分组、软删除单次委托、回调与重复/已删除输入、间接泛型路径、外部条件覆盖、无条件删除保护。
- Search：256 分组、mget 首批提前执行和结果顺序、失败即停、非法删除输入、hooks/refresh、条件删除保护和逻辑表达式。

H2 集成测试验证 JPA 的真实事务与 SQL 行为；Mongo/Search 使用后端边界测试验证请求与回调。性能证据是减少的解析次数、显式 flush 次数和全量中间列表，不等同于生产环境吞吐压测。

联合验证命令：

```sh
mvn -pl common-data-jpa,common-data-mongo,common-data-search,common-data-jpa-tenant -am \
  '-Dtest=*,!LoggingFilterTest#shouldLogRequestBodyWhenRequestHasHandledExceptionMarker' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

排除的一项为改动前已失败的 `common-starter` 日志测试：生产代码以 DEBUG 输出，测试只收集 INFO，因此断言收到空日志。该项未随本次数据模块重构修改；其他依赖模块测试照常执行。

2026-09-09 验证结果：BUILD SUCCESS，218 项测试，0 失败、0 错误。其中 JPA 112 项、Mongo 27 项、Search 28 项、依赖模块 51 项；tenant 模块编译通过。`git diff --check` 通过。
