# ORM 查询锁调研

核对日期：2026-12-11。以 Java/JVM 为主，兼列其他语言的代表性实现。版本以链接所指的规范、文档或源码为准；以下是文档与源码核对，没有做数据库实测。

**结论：** Jakarta Persistence 标准化了实体的乐观锁和悲观锁，Hibernate 扩展了 `NOWAIT` / `SKIP LOCKED` 等冲突策略，Spring Data JPA 将锁模式声明下传给 JPA 提供者。jOOQ、Jimmer、Ebean 和 Exposed 提供更贴近数据库的类型化 API；和本仓库更接近的 Spring Data JDBC 只为派生查询提供悲观读/写模式；MyBatis(-Plus) 主要通过自写 SQL 或追加 SQL 片段实现锁定读。各自的入口、方言限制和来源见下表。

## 比较口径

- **锁强度**：如排他/更新锁（`FOR UPDATE`）、共享锁（`FOR SHARE`），以及 PostgreSQL 较弱的 `FOR NO KEY UPDATE`、`FOR KEY SHARE`。
- **冲突策略**：使用数据库默认行为、等待指定时长、立即报错（`NOWAIT`）、跳过已锁行（`SKIP LOCKED`）。**锁目标**是另一项能力，例如 `OF <表或别名>`；具体语法由数据库决定。这三项的典型例子见 [PostgreSQL SELECT：锁定子句][pg]。
- **乐观锁**通过校验版本等条件检测冲突；标记 `@Version` 或配置更新拦截器不等于在 `SELECT` 时锁行。下文区分显式查询乐观锁与仅在更新时做的并发校验。[Jakarta Persistence 3.2 §3.5.1–3.5.3][jpa-opt]

## Java / JVM

| 框架 | 查询锁 API、模式和冲突策略 | 方言限制、原生 SQL 与来源 |
| --- | --- | --- |
| **Jakarta Persistence 3.2**（规范） | JPQL / Criteria `Query.setLockMode()`、`TypedQuery.setLockMode()`，或 `@NamedQuery(lockMode = …)`。有 `OPTIMISTIC`、`OPTIMISTIC_FORCE_INCREMENT`（`READ`、`WRITE` 分别为这两种的旧别名）、`PESSIMISTIC_READ`、`PESSIMISTIC_WRITE`、`PESSIMISTIC_FORCE_INCREMENT`，以及 `NONE`。悲观锁范围可用 `jakarta.persistence.lock.scope` 的 `NORMAL` / `EXTENDED` 调整。`jakarta.persistence.lock.timeout` 以毫秒计，`0` 请求不等待，但只是提示；没有标准 `SKIP LOCKED` 开关。 | 非 `NONE` 的查询锁要求事务活动且持久化上下文已加入事务。JPA 查询锁 API 不为原生 SQL 提供可移植的锁模式；使用 `createNativeQuery` 时在 SQL 中指定数据库锁定子句。[锁模式与提示][jpa-modes] · [查询锁][jpa-query] · [Query.setLockMode API][jpa-api] · [原生 SQL][jpa-native] |
| **Hibernate ORM 7.2**（JPA 提供者） | 可用上述 JPA API，也可用 `SelectionQuery.setHibernateLockMode(LockMode)`、`setLockMode(alias, LockMode)`。`UPGRADE_NOWAIT` / `UPGRADE_SKIPLOCKED` 分别对应手册中的 `PESSIMISTIC_WRITE` 加锁超时提示 `0` / `-2`；`-2` 是 Hibernate 扩展。`org.hibernate.LockOptions` 自 Hibernate 7 起已标记弃用并计划从公开 API 移除。 | `PESSIMISTIC_READ` 优先共享锁；方言不支持时可改用其他模式。手册举例：Oracle / PostgreSQL 用 `FOR UPDATE SKIP LOCKED`，SQL Server 用 `ROWLOCK, UPDLOCK, READPAST`。Oracle 上某些 `DISTINCT`、`GROUP BY`、`UNION` 或派生表查询会先查实体、再发 SQL 加锁（follow-on locking）。原生 SQL 可自己写锁定子句。[模式与方言][hib-modes] · [二次加锁][hib-follow] · [SelectionQuery API][hib-query] · [LockOptions 弃用说明][hib-options] · [原生 SQL][hib-native] |
| **Spring Data JPA** | `@Lock(LockModeType.…​)` 可用于查询方法，也可重新声明继承的 CRUD 方法并加注解。`@QueryHints` 可传 JPA 或提供者提示。从仓库查询源码可见，设置最终调用 JPA `Query.setLockMode()`。 | 等待与跳过行为取决于底层提供者和数据库；`@Lock(READ)` 中的 `READ` 是 JPA 乐观锁别名。对于 `@NativeQuery` / `@Query(nativeQuery = true)`，把锁子句写入 SQL，别把 `@Lock` 当作原生 SQL 的可移植开关。[锁注解][spring-jpa] · [查询提示与原生查询][spring-jpa-query] · [应用锁模式源码][spring-jpa-src] |
| **Spring Data JDBC** | 派生查询可用 `@Lock`，取 Spring Data Relational 自己的 `PESSIMISTIC_READ` / `PESSIMISTIC_WRITE`。 | 某些数据库将两种模式实现成相同的锁；不支持以字符串声明的 `@Query` 上的 `@Lock`，该注解当前会被忽略并记录警告。字符串查询要锁定读时，可直接在 SQL 里写方言子句。[官方事务文档：Locking][spring-jdbc] |
| **jOOQ 3.21**（SQL DSL） | `forUpdate()`、`forShare()`、`forNoKeyUpdate()`、`forKeyShare()`；可以 `of(表/字段)` 指定目标。策略用 `noWait()`、`skipLocked()`、`wait(int seconds)`。 | 各方法的 `@Support` 列出支持的方言/最低版本；例如 PostgreSQL 支持两种较弱强度，MySQL 8.0 在 `noWait()` / `skipLocked()` 列表中。支持可能来自模拟，而非原生语法：例如 `WAIT n` 在 PostgreSQL、MySQL 可由 jOOQ 设置数据库超时实现。可用 plain SQL；`UpdatableRecord` 的乐观锁另属 CRUD 功能。[锁强度][jooq-mode] · [锁目标][jooq-of] · [等待策略][jooq-wait] · [等待模拟源码][jooq-render] · [plain SQL][jooq-raw] · [乐观 CRUD][jooq-opt] |
| **MyBatis 3 / MyBatis-Plus**（SQL 映射与封装） | MyBatis 在 mapper XML `<select>`、`@Select` 或 `@SelectProvider` 中直接写 SQL，按数据库选 `FOR UPDATE`、`FOR SHARE`、`NOWAIT` / `SKIP LOCKED` 或表提示；`databaseId` 可配置方言专用语句。MyBatis-Plus 的 `Wrapper.last("FOR UPDATE")` 等只是追加 SQL 片段，没有把模式或等待策略抽象成类型化查询锁。 | 追加片段必须受控并符合当前数据库语法；锁定读需要真的发 SQL，XML 可为专用语句配置 `useCache="false" flushCache="true"`（分别绕过二级缓存、清除本地与二级缓存）。MyBatis-Plus `OptimisticLockerInnerInterceptor` + `@Version` 用于并发**更新**，不锁 SELECT。[MyBatis XML][mybatis-xml] · [MyBatis 注解][mybatis-java] · [Wrapper.last][plus-last] · [Plus 乐观锁插件][plus-opt] |
| **MyBatis-Flex** | `QueryWrapper.forUpdate()` / `forUpdateNoWait()` 分别直接添加 `FOR UPDATE` / `FOR UPDATE NOWAIT` 后缀。 | 方法名称封装了 SQL，但这两个方法不做方言转换，取决于数据库是否接受该后缀。[QueryWrapper 源码][flex] |
| **Jimmer v0.12.6** | `forUpdate()`、`forUpdate(boolean)`、`forUpdate(LockMode, LockWait)`；强度 `UPDATE` / `SHARE` / `PG_NO_KEY_UPDATE` / `PG_KEY_SHARE`；策略 `DEFAULT` / `NO_WAIT` / `SKIP_LOCKED` / `seconds(n)`，其中 `seconds(0)` 等于 `NO_WAIT`。共享强度与跳过已锁行组合由 Jimmer 拒绝。 | PostgreSQL 支持四种强度，不支持正数 `seconds(n)`；Oracle 的 `UPDATE` 支持 `NOWAIT`、`SKIP LOCKED`、`WAIT n`；MySQL 方言对 `UPDATE` / `SHARE` 支持默认和 `NO_WAIT`，仅对 `UPDATE` 支持 `SKIP_LOCKED`，不接受正数等待；SQL Server 对 `UPDATE` 支持默认及跳过策略（`UPDLOCK, ROWLOCK`，跳过时加 `READPAST`），不接受 `NO_WAIT`。[查询 API][jimmer-api] · [强度][jimmer-mode] · [策略][jimmer-wait] · [组合校验][jimmer-combo] · [PostgreSQL 方言][jimmer-pg] · [PostgreSQL/Oracle 测试][jimmer-test] · [MySQL 方言][jimmer-mysql] · [SQL Server 方言][jimmer-mssql] |
| **Ebean 18.6.0** | `forUpdate()` / `forUpdateNoWait()` / `forUpdateSkipLocked()`；通用入口 `withLock(LockType, LockWait)`。强度 `DEFAULT` / `UPDATE`，以及标注为 PostgreSQL 专用的 `NO_KEY_UPDATE` / `SHARE` / `KEY_SHARE`；策略 `WAIT` / `NOWAIT` / `SKIPLOCKED`，`WAIT` 表示普通锁定子句，没有数值等待参数。 | PostgreSQL 平台渲染四种强度并追加所选冲突策略；基础 `DatabasePlatform` 若没有实现则记录日志并原样返回 SQL，因此不能仅凭调用存在断言已加锁。`DB.findNative()` 可手写 SQL 并映射为实体。[QueryBuilder][ebean-api] · [锁枚举][ebean-modes] · [PostgreSQL 实现][ebean-pg] · [基础方言][ebean-base] · [原生 SQL][ebean-raw] |
| **EclipseLink 4.0**（JPA 提供者） | 除 JPA 锁模式外，有 `eclipselink.pessimistic-lock` 提示：`NoLock`、`Lock`（`FOR UPDATE`）、`LockNoWait`（`FOR UPDATE` 加不等待）。另有 `eclipselink.pessimistic.lock.timeout.unit` 扩展；该锁提示没有列出 `SKIP LOCKED`。 | 原生 SQL 必须自行锁住结果行；要使用数据库特有的跳过语法，可在数据库支持时直接写入 SQL。[锁提示][eclipse-mode] · [等待时间单位][eclipse-unit] · [原生 SQL 与提示][eclipse-native] |
| **JetBrains Exposed**（Kotlin） | `forUpdate` 接收方言专用 `ForUpdateOption`。PostgreSQL 有四种锁强度与 `NO_WAIT` / `SKIP_LOCKED`；MySQL 有 `FOR UPDATE` / `FOR SHARE` 与 `NO_WAIT` / `SKIP_LOCKED`；Oracle 有 `NOWAIT` / `WAIT n` / `SKIP LOCKED`。 | 可选项按方言区分，不应把某一数据库的选项视作通用。[`ForUpdateOption.kt` 源码][exposed] |

## 数据库限制

| 数据库 | 一手资料确认的行为 |
| --- | --- |
| **PostgreSQL** | 四种强度，`OF` 可指定要锁的查询表，支持 `NOWAIT` / `SKIP LOCKED`。两种策略只作用于行锁，所需表锁仍按通常方式获取；跳过已锁行会得到不一致的结果视图，适合队列式消费，不适合一般一致性读取。`DISTINCT`、聚合等查询形态限制锁定子句。[PostgreSQL SELECT][pg] |
| **MySQL 8.4 / InnoDB** | `FOR UPDATE` / `FOR SHARE` 均支持 `NOWAIT` / `SKIP LOCKED`，后二者只作用于行锁。锁定读需要关闭自动提交（如显式开启事务）；锁在提交或回滚时释放。外层的锁定子句不会自动锁住子查询读取的行。[InnoDB locking reads][mysql] |
| **Oracle** | `FOR UPDATE` 可带 `OF`、`NOWAIT`、`WAIT n` 或 `SKIP LOCKED`；普通形式默认等待。查询形态有限制，例如 `DISTINCT`、聚合及某些视图；表级排他锁仍可能让 `WAIT` / `SKIP LOCKED` 阻塞。[Oracle SELECT：FOR UPDATE][oracle] |
| **SQL Server** | 使用表提示：`UPDLOCK` 取更新锁，`NOWAIT` 请求遇锁立即返回，`READPAST` 跳过行锁但不跳页锁，且受隔离级别及 `READ_COMMITTED_SNAPSHOT` 等设置约束。框架用 `READPAST` 模拟跳过时，不能假定与 PostgreSQL 完全同义。[SQL Server table hints][mssql] |

## 其他语言

| 框架 | 查询锁入口与限制 |
| --- | --- |
| **Django 5.2（Python）** | `select_for_update(nowait, skip_locked, of, no_key)`；`of` 限定查询中的模型，`no_key` 仅 PostgreSQL。部分后端不支持所请求的选项时抛错；SQLite 上不生成锁子句、调用没有效果。[QuerySet 文档][django] |
| **SQLAlchemy 2.0（Python）** | `with_for_update(nowait, read, of, skip_locked, key_share)`；`read`、`key_share` 等随方言映射为不同强度组合，部分方言会忽略某些选项（如 `nowait`）。[Core Select API][sqla] |
| **GORM（Go）** | `clause.Locking{Strength, Table, Options}`；可声明 `UPDATE`、`SHARE`，指定锁目标，以及 `NOWAIT` / `SKIP LOCKED`，执行以数据库支持为准。[Advanced Query：Locking][gorm] |
| **TypeORM（TypeScript）** | `setLock()` 支持乐观、悲观读/写，以及 `for_no_key_update` / `for_key_share`；`setOnLocked('nowait'\|'skip_locked')` 设置冲突策略，具体组合见驱动支持表。SQL Server 的 `dirty_read` 对应读未提交提示，不是一个查询锁模式。[QueryBuilder：Set locking][typeorm] |
| **Rails Active Record（Ruby）** | `.lock` / `.lock!` 默认 `FOR UPDATE`，也可传 `FOR UPDATE NOWAIT` 或 `LOCK IN SHARE MODE` 这类方言 SQL；`with_lock` 在事务中取得锁后运行代码块。[Pessimistic Locking API][rails] |
| **Laravel（PHP）** | Query Builder 提供 `sharedLock()`、`lockForUpdate()`；文档示例将锁定读和更新放在事务里。[Query Builder：Pessimistic Locking][laravel] |
| **EF Core（.NET）** | concurrency token 在 `SaveChanges()` 时检测乐观并发冲突；内置查询级悲观锁 API 仍有未关闭的功能请求。[并发处理文档][ef-concurrency] · [官方 issue #26042][ef-lock] |

## 本仓库的取舍

- `LockOptions` 分开表达锁强度和冲突策略。首版覆盖 MySQL 8.0+（InnoDB）与 PostgreSQL 9.5+ 原生支持的 `UPDATE` / `SHARE` 和 `DEFAULT` / `NOWAIT` / `SKIP_LOCKED`；内置方言不支持时明确报错。
- 正数等待时长在各数据库中可能依赖 `WAIT n` 语法，也可能需要另设会话超时。首版不模拟统一的等待时长，应用可分别使用事务超时和数据库锁等待超时。`OF` 锁目标和 PostgreSQL 专用锁强度也暂不纳入通用选项。
- 锁定读要求同一数据源的读写事务。自定义查询通过 `QueryStatement.RenderContext` 接收锁请求，按方言生成 SQL。内置主键查询拒绝 `SKIP_LOCKED`，避免将锁冲突误判为记录不存在。

使用示例和运行时注意事项见[悲观锁参考文档](../../../infra-docs/modules/ROOT/pages/data-access/persistence/pessimistic-locking.adoc)。

[pg]: https://www.postgresql.org/docs/current/sql-select.html#SQL-FOR-UPDATE-SHARE
[jpa-opt]: https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2#a2056
[jpa-modes]: https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2#a2132
[jpa-query]: https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2#a4385
[jpa-api]: https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2#_query_
[jpa-native]: https://jakarta.ee/specifications/persistence/3.2/jakarta-persistence-spec-3.2#a4427
[hib-modes]: https://docs.hibernate.org/orm/7.2/userguide/html_single/Hibernate_User_Guide.html#locking-LockMode
[hib-follow]: https://docs.hibernate.org/orm/7.2/userguide/html_single/Hibernate_User_Guide.html#locking-follow-on
[hib-query]: https://docs.hibernate.org/orm/7.2/javadocs/org/hibernate/query/SelectionQuery.html
[hib-options]: https://docs.hibernate.org/orm/7.2/javadocs/org/hibernate/LockOptions.html
[hib-native]: https://docs.hibernate.org/orm/7.2/userguide/html_single/Hibernate_User_Guide.html#sql
[spring-jpa]: https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html
[spring-jpa-query]: https://docs.spring.io/spring-data/jpa/reference/jpa/query-methods.html
[spring-jpa-src]: https://github.com/spring-projects/spring-data-jpa/blob/main/spring-data-jpa/src/main/java/org/springframework/data/jpa/repository/query/AbstractJpaQuery.java#L255-L266
[spring-jdbc]: https://docs.spring.io/spring-data/relational/reference/jdbc/transactions.html#jdbc.locking
[jooq-mode]: https://www.jooq.org/javadoc/3.21.x/org.jooq/org/jooq/SelectForUpdateStep.html
[jooq-of]: https://www.jooq.org/javadoc/3.21.x/org.jooq/org/jooq/SelectForUpdateOfStep.html
[jooq-wait]: https://www.jooq.org/javadoc/3.21.x/org.jooq/org/jooq/SelectForUpdateWaitStep.html
[jooq-render]: https://github.com/jOOQ/jOOQ/blob/version-3.21.0/jOOQ/src/main/java/org/jooq/impl/ForLock.java#L190-L214
[jooq-raw]: https://www.jooq.org/doc/3.21/manual/sql-building/plain-sql/
[jooq-opt]: https://www.jooq.org/doc/3.21/manual/sql-execution/crud-with-updatablerecords/optimistic-locking/
[mybatis-xml]: https://mybatis.org/mybatis-3/sqlmap-xml.html#select
[mybatis-java]: https://mybatis.org/mybatis-3/java-api.html#Mapper_Annotations
[plus-last]: https://baomidou.com/en/guides/wrapper#last
[plus-opt]: https://baomidou.com/en/plugins/optimistic-locker/
[flex]: https://github.com/mybatis-flex/mybatis-flex/blob/main/mybatis-flex-core/src/main/java/com/mybatisflex/core/query/QueryWrapper.java
[jimmer-api]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/ast/query/ConfigurableRootQuery.java#L115-L124
[jimmer-mode]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/ast/query/LockMode.java#L3-L29
[jimmer-wait]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/ast/query/LockWait.java#L5-L39
[jimmer-combo]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/ast/impl/query/ForUpdate.java#L13-L24
[jimmer-pg]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/dialect/PostgresDialect.java#L593-L623
[jimmer-test]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/test/java/org/babyfish/jimmer/sql/query/ForUpdateTest.java#L47-L107
[jimmer-mysql]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/dialect/MySqlDialect.java#L96-L126
[jimmer-mssql]: https://github.com/babyfish-ct/jimmer/blob/v0.12.6/project/jimmer-sql/src/main/java/org/babyfish/jimmer/sql/dialect/SqlServerDialect.java#L221-L232
[ebean-api]: https://github.com/ebean-orm/ebean/blob/18.6.0/ebean-api/src/main/java/io/ebean/QueryBuilder.java#L519-L567
[ebean-modes]: https://github.com/ebean-orm/ebean/blob/18.6.0/ebean-api/src/main/java/io/ebean/Query.java#L156-L205
[ebean-pg]: https://github.com/ebean-orm/ebean/blob/18.6.0/platforms/postgres/src/main/java/io/ebean/platform/postgres/PostgresPlatform.java#L126-L150
[ebean-base]: https://github.com/ebean-orm/ebean/blob/18.6.0/ebean-api/src/main/java/io/ebean/config/dbplatform/DatabasePlatform.java#L691-L710
[ebean-raw]: https://ebean.io/docs/query/native-sql
[eclipse-mode]: https://eclipse.dev/eclipselink/documentation/4.0/jpa/extensions/jpa-extensions.html#pessimistic-lock
[eclipse-unit]: https://eclipse.dev/eclipselink/documentation/4.0/jpa/extensions/jpa-extensions.html#pessimistic-lock-timeout-unit
[eclipse-native]: https://eclipse.dev/eclipselink/documentation/3.0/concepts/queries006.htm
[exposed]: https://github.com/JetBrains/Exposed/blob/main/exposed-core/src/main/kotlin/org/jetbrains/exposed/v1/core/vendors/ForUpdateOption.kt
[mysql]: https://docs.oracle.com/cd/E17952_01/mysql-8.4-en/innodb-locking-reads.html
[oracle]: https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/SELECT.html
[mssql]: https://learn.microsoft.com/en-us/sql/t-sql/queries/hints-transact-sql-table
[django]: https://docs.djangoproject.com/en/5.2/ref/models/querysets/#select-for-update
[sqla]: https://docs.sqlalchemy.org/en/20/core/selectable.html#sqlalchemy.sql.expression.GenerativeSelect.with_for_update
[gorm]: https://gorm.io/docs/advanced_query.html#Locking
[typeorm]: https://typeorm.io/docs/query-builder/select-query-builder/#set-locking
[rails]: https://api.rubyonrails.org/classes/ActiveRecord/Locking/Pessimistic.html
[laravel]: https://laravel.com/docs/12.x/queries#pessimistic-locking
[ef-concurrency]: https://learn.microsoft.com/en-us/ef/core/saving/concurrency
[ef-lock]: https://github.com/dotnet/efcore/issues/26042
