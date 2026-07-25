# Changelog

## [[Unreleased]]

### Added

### Changed

### Deprecated

### Removed

### Fixed

### Security

## [0.1.6] - 2026-07-25

### Added

- Maven 路径查找支持插件自定义配置，优先使用插件设置中指定的 Maven 路径。
- 捆绑 Maven 查找支持多个版本目录（maven3、maven39、maven311 等）并自动扫描。

### Changed

- Maven 路径查找优先级调整为：插件配置 > IDEA Maven 配置 > MAVEN_HOME/M2_HOME > IDEA 捆绑 Maven。
- 优化 Maven 命令构建方式，避免路径含空格时参数拆分错误。
- 错误提示文案更准确，引导用户检查 IDEA、环境变量或插件配置。

### Fixed

- 优化 Maven 未找到时的错误提示，显示详细的诊断信息和多种解决方案。
- 修复插件 Maven 配置（`MavenConfig.mavenHome`）未生效的问题。
- 修复 `~`、相对路径等特殊情况无法正确解析 Maven 路径的问题。
- 修复 IDEA 捆绑 Maven 路径写死导致新版 IDEA 上找不到 Maven 的问题。

## [0.1.5] - 2026-07-04

### Added

- 服务树中服务按名称字母顺序自动排序。
- 刷新服务树时保持服务器节点的展开状态。

### Changed

- 服务器密码改用 IntelliJ PasswordSafe 独立存储，不再序列化到 `ecds-deploy.xml`。

## [0.1.4] - 2026-07-01

### Changed

- 优化 Maven 查找优先级：IDEA 配置 > 系统环境变量 > IDEA 绑定，确保一致性。
- Maven 路径增加可执行权限检测，权限不足时自动回退到下一优先级。

### Fixed

- Maven 打包时使用项目配置的 JDK，解决因 IDEA 进程 JDK 与项目 JDK 不一致导致的编译失败问题。

## [0.1.3] - 2026-06-28

### Fixed

- Plugin icon display in JetBrains Marketplace by using official `META-INF/pluginIcon.svg` convention.

## [0.1.2] - 2026-06-28

### Added

- Plugin icon for JetBrains Marketplace display.

### Fixed

- Tool window icon not showing on first launch without clicking the button.

[[Unreleased]]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.6...HEAD
[0.1.6]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.5...0.1.6
[0.1.5]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.4...0.1.5
[0.1.4]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.3...0.1.4
[0.1.3]: https://github.com/feizin/ecds-deploy-helper/compare/0.1.2...0.1.3
[0.1.2]: https://github.com/feizin/ecds-deploy-helper/commits/0.1.2
