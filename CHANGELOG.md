# TODAY INFRA 更新日志

本文件按 [Keep a Changelog](https://keepachangelog.com/) 记录各版本面向用户的变更。

## [Unreleased]

### Added

- `FeatureDetector` 可通过 `Feature.MICROMETER_OBSERVATION`、`Feature.MICROMETER_CORE` 和 `Feature.MICROMETER_CONTEXT_PROPAGATION` 分别检测类路径上的 Micrometer 模块。
- `Feature` 新增 Netty Buffer、Jakarta Validation、Jakarta Transactions、HikariCP、JAXB、SnakeYAML、ROME 及 WebJars Locator Core 和 Lite 的类路径检测常量。
- 支持通过 `infra-starter-log4j2` 选用 Log4j2 日志后端。
- `MockEnvironment` 支持对象属性；`MockRestServiceServer` 支持匹配完整参数值列表、请求头值列表和查询参数名数量。
- MockMvc 支持断言 Cookie 的 `Partitioned` 标志和扩展属性，以及用比较模式和自定义比较器断言 JSON。
- `MockMvcBuilders.routerFunctions(...)`、`MockMvcWebTestClient.bindToRouterFunction(...)` 和 `RestTestClient.bindToRouterFunction(...)` 支持在进程内测试 MVC 函数式路由。独立测试可配置路径解析器和 API 版本策略。
- `WebTestClient` 支持默认和单次请求的 API 版本、`exchangeSuccessfully()`、无参 `returnResult()`、映射值断言和自定义 JSON 比较器。
- MockMvc 可通过 `.apply(SharedHttpSessionConfigurer.sharedHttpSession())` 在连续请求间复用会话，直到会话失效或过期。
- `WebTestClientResponse.from(...)` 支持使用 AssertJ 验证响应状态、头、Cookie、正文及 JSON，并复用客户端的 JSON 编解码器进行类型转换。
- `MockClientHttpResponse()` 可直接创建正文为空的 `200 OK` 响应。
- `MockMvcBuilders.routerFunctions(...)` 支持通过 `setCustomHandlerMapping(...)` 自定义 `RouterFunctionMapping`，保留 MVC 的路径解析、消息转换及拦截器配置。
- `JsonComparator.of(...)` 及测试客户端、MockMvc、MockRestServiceServer 和 AssertJ 的 JSON 比较优先使用可选的 JsonUnit，未引入时继续使用 JSONassert。
- TestContext 在测试方法执行前使用已有应用上下文中的 `ObservationRegistry`，方法结束后恢复原注册表；缺少 Micrometer Observation 或 Context Propagation 时自动跳过。
- `RestClient`、`RestTemplate` 和 `RestTestClient` 支持将 multipart 响应读取为 `MultiValueMap<String, Part>`，可配置分片数量、头部大小、内存和磁盘用量上限。阻塞式客户端无需引入 `infra-webmvc` 即可解析响应。

### Changed

- `Part`、`ProgressListener` 和 multipart 解析异常迁至 `infra.http.converter.multipart`，`StringPartEditor` 和 `ByteArrayMultipartEditor` 迁至其 `support` 子包。请更新导入并重新编译。MVC 请求继续使用 `infra.web.multipart.MultipartParser`，同名分片分别计入数量上限。
- `FormHttpMessageConverter` 专用于 URL 编码表单。请将 multipart 读写及分片转换器配置迁移到 `MultipartHttpMessageConverter`。MVC 读取 `@RequestBody MultiValueMap<String, Part>` 时复用当前请求的分片。
- 1.0 开发线的 Maven groupId 改为 `cn.infra-tech`，应用 Gradle 插件 ID 改为 `cn.infra-tech.application`，Java 包名仍为 `infra.*`。
- 响应式 `MockServerHttpRequest` 的 `sslInfo(...)` 现在返回构建器，支持链式调用。已编译的调用方需重新编译。

### Removed

- 移除 `WebUtils.cleanupMultipartRequest(parts)`。请改用 `infra.http.converter.multipart.MultipartUtils.cleanupParts(parts)`，可用于批量清理请求或响应分片。
- 移除 `AllEncompassingFormHttpMessageConverter`。默认配置会分别注册 `FormHttpMessageConverter` 和 `MultipartHttpMessageConverter`。
- 移除 `infra.test.web.client.MockMvcClientHttpRequestFactory`。请改用 `infra.test.web.mock.client.MockMvcClientHttpRequestFactory` 并重新编译。
- 移除绕过传入路由的 `WebTestClient.bindToRouterFunction(...)` 及其 `MockServerSpec`、`RouterFunctionSpec`、`MockServerConfigurer`。请改用 `MockMvcWebTestClient.bindToRouterFunction(...)` 并重新编译。

### Fixed

- `@Sql` 脚本路径支持测试环境占位符，`ReflectionTestUtils` 对 CGLIB 未拦截的方法调用实际目标对象。
- 修复 MockMvc 客户端上传 multipart 时丢失表单字段和文件、传递多条 Cookie 时丢失值，以及模拟响应遗漏 Cookie 属性的问题。
- MVC 保留 `multipart/mixed` 请求中的无名分片，以及 `multipart/related` 请求中的分片名和文件名。
- 修复两个测试客户端对 JSON 空值进行带类型 JSONPath 断言时的异常，以及 WebTestClient 主动读取未消费内容时未释放缓冲区的问题。
- 修复并行构建 MockMvc 请求时 `Date` 请求头可能使用错误时间的问题。
- AOT 扫描会发现 `@ParameterizedClass` 等 JUnit Jupiter 类模板中声明和继承的多层 `@Nested` 测试，并为它们生成上下文初始化器映射。
- 测试客户端的 XPath 节点计数在没有节点列表时返回 `0`，并明确响应头、Cookie 属性、JSONPath 和响应体断言回调的可空性。
