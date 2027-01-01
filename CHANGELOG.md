# TODAY INFRA 更新日志

本文件按 [Keep a Changelog](https://keepachangelog.com/) 记录各版本面向用户的变更。

## [Unreleased]

### Added

- 支持通过 `infra-starter-log4j2` 选用 Log4j2 日志后端。

### Changed

- 1.0 开发线的 Maven groupId 改为 `cn.infra-tech`，应用 Gradle 插件 ID 改为 `cn.infra-tech.application`，Java 包名仍为 `infra.*`。

### Removed

- 移除 `infra.test.web.client.MockMvcClientHttpRequestFactory`。请改用 `infra.test.web.mock.client.MockMvcClientHttpRequestFactory` 并重新编译。
