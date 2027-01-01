# TODAY INFRA 更新日志

本文件按 [Keep a Changelog](https://keepachangelog.com/) 记录各版本面向用户的变更。

## [Unreleased]

### Added

- 支持通过 `infra-starter-log4j2` 选用 Log4j2 日志后端。
- `MockEnvironment` 支持对象属性；`MockRestServiceServer` 支持匹配完整参数值列表、请求头值列表和查询参数名数量。
- MockMvc 支持断言 Cookie 的 `Partitioned` 标志和扩展属性，以及用比较模式和自定义比较器断言 JSON。

### Changed

- 1.0 开发线的 Maven groupId 改为 `cn.infra-tech`，应用 Gradle 插件 ID 改为 `cn.infra-tech.application`，Java 包名仍为 `infra.*`。

### Removed

- 移除 `infra.test.web.client.MockMvcClientHttpRequestFactory`。请改用 `infra.test.web.mock.client.MockMvcClientHttpRequestFactory` 并重新编译。

### Fixed

- `@Sql` 脚本路径支持测试环境占位符，`ReflectionTestUtils` 对 CGLIB 未拦截的方法调用实际目标对象。
- 修复 MockMvc 客户端上传 multipart 时丢失表单字段和文件、传递多条 Cookie 时丢失值，以及模拟响应遗漏 Cookie 属性的问题。
- 修复两个测试客户端对 JSON 空值进行带类型 JSONPath 断言时的异常，以及 WebTestClient 主动读取未消费内容时未释放缓冲区的问题。
