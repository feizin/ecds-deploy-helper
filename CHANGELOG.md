# Changelog

## [Unreleased]

### Added

### Changed

### Deprecated

### Removed

### Fixed

### Security

## [0.1.9] - 2026-12-02

### Changed

- IntelliJ IDEA 兼容上限从 `262.*` 扩展至 `263.*`，支持 IDEA 2026.3 接收插件更新。

## [0.1.8] - 2026-12-02

### Added

- 新增 `gradle-local.properties.example` 本地发布配置模板。
- 新增远程命令构造单元测试，覆盖脚本、普通命令、Shell 运算符及工作目录转义。

### Changed

- IntelliJ IDEA 兼容上限从 `261.*` 扩展至 `262.*`。
- `verifyPlugin` 支持本地 IDE 路径优先、未配置时使用推荐 IDE，不再强制依赖固定的 macOS 安装路径。

### Fixed

- 修复多服务后台任务日志写入当前活跃标签页导致的串台问题，日志现在按服务 ID 定向输出。
- 修复 `pkill`、`systemctl` 等普通远程命令被错误添加 `sh` 的问题，并完善 Shell 脚本识别和工作目录转义。
- 修正一键发版结果判断：启动或前端上传后命令失败不再显示成功；停止脚本或上传前命令失败并继续时明确标记警告；未启动服务时明确提示。
- 移除前端构建后按 8888 端口强制终止 Node 进程及端口占用自动重试，避免误杀其他本地服务。
- 前端远程目录检查或备份失败时立即中断上传，避免无可用备份时覆盖现有产物。
- 修复 GitHub Actions 发布流程无法读取 `PUBLISH_TOKEN`、签名证书和私钥等环境变量的问题。

### Security

- 发布 Token 和签名私钥密码迁移到被 Git 忽略的 `gradle-local.properties`，CI 发布改为读取仓库 Secrets 注入的环境变量，避免敏感信息继续写入版本控制。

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

[Unreleased]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.9...HEAD
[0.1.9]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.8...0.1.9
[0.1.8]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.7...0.1.8
[0.1.7]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.6...0.1.7
[0.1.6]: https://github.com/feizin/ecds-deploy-helper/commits/0.1.6
