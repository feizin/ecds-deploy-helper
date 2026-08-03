# Changelog

## [[Unreleased]]

### Added

### Changed

### Deprecated

### Removed

### Fixed

### Security

## [0.1.7] - 2026-08-01

### Added

- 前端服务构建支持，自动检测 Node.js 环境和包管理器（npm/yarn/pnpm）执行构建。
- Node.js 路径解析：优先使用服务配置，回退到常见安装路径和系统 PATH。
- webpack 端口占用自动重试，构建后自动清理残留进程。
- webpack progress 日志优化，只在每 10% 进度时输出，减少刷屏。
- 一键发版按钮在选中前端服务时自动禁用。

### Changed

- 备份目录前缀从 `backup-` 改为 `ecds-`。

## [0.1.6] - 2026-07-25

### Added

- Maven 路径查找支持插件自定义配置，优先使用插件设置中指定的 Maven 路径。
- 捆绑 Maven 查找支持多个版本目录（maven3、maven39、maven311 等）并自动扫描。

### Changed

- Maven 路径查找优先级调整为：插件配置 > IDEA Maven 配置 > MAVEN_HOME/M2_HOME > IDEA 捆绑 Maven。
- 优化 Maven 命令构建方式，避免路径含空格时参数拆分错误。
- 错误提示文案更准确，引导用户检查 IDEA、环境变量或插件配置。

### Fixed

- 修复 IDEA 捆绑 Maven 路径匹配不准确的问题，支持 macOS 应用路径中包含空格的场景。
- 修复 mvn 命令路径含空格时 ProcessBuilder 参数被截断的问题。

[[Unreleased]]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.7...HEAD
[0.1.7]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.6...0.1.7
[0.1.6]: https://github.com/feizin/ecds-deploy-helper/commits/0.1.6
