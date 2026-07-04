# Changelog

## [Unreleased]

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
