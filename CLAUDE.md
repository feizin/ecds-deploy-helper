# CLAUDE.md

本文件为 Claude Code (claude.ai/code) 提供此仓库的代码开发指南。

## 项目概述

ECDS Deploy Helper 是一款 IntelliJ IDEA 插件（Kotlin），用于简化 Java 应用部署流程。它提供从 Maven 打包到远程服务器部署的一键流水线，通过 SSH/SFTP 完成文件上传和远程命令执行。基于 IntelliJ Platform SDK 2025.1 开发，使用 sshj 库处理 SSH 操作。

## 构建系统

使用 Gradle 构建，IntelliJ Platform Gradle Plugin 版本 2.16.0。

- **构建插件**：`./gradlew buildPlugin`
- **运行 IDE 调试**：`./gradlew runIde`
- **运行测试**：`./gradlew check`（在 `.run/Run Tests.run.xml` 中已定义）
- **验证插件兼容性**：`./gradlew verifyPlugin`（验证本地 IntelliJ IDEA 安装 `/Users/feizin/Applications/IntelliJ IDEA.app`）
- **发布到 JetBrains Marketplace**：`./gradlew publishPlugin`

## 架构设计

插件采用分层架构，各层职责清晰分离：

### 配置层（`config/`）
- `DeploySettings` — 项目级 `PersistentStateComponent`，将所有插件状态存储在 `.idea/ecds-deploy.xml` 中。管理服务器、服务和 Maven 配置。
- `ServerConfig` — 数据类，密码字段标记 `@Transient`（不序列化到 XML），密码通过 IntelliJ `PasswordSafe` 存储。
- `ServiceConfig` — 通过 `serverId` 关联服务到服务器，定义部署路径、启停命令和 JAR 匹配模式。
- `MavenConfig` — Maven 主目录路径和默认构建命令。

### SSH 层（`ssh/`）
- `SshClient` — 封装 sshj 库。提供 `connect()`、`executeCommand()`（支持流式 stdout/stderr 回调）、`uploadFile()`（SFTP）和 `ensureRemoteDirectory()`。
- `SshManager` — 单例连接池（`ConcurrentHashMap<String, SshClient>`），以服务器 ID 为键。连接在多个操作间复用。

### Maven 层（`maven/`）
- `MavenBuildService` — 通过 `ProcessBuilder` 执行本地 Maven 构建，解析 "Building jar:" 输出来获取精确产物路径，并回退到扫描 `target/` 目录（包括子模块的 target）。按以下优先级解析 Maven 主目录：IDEA 设置 > `MAVEN_HOME` 环境变量 > 捆绑的 Maven。
- `BuildResult` — 成功状态/退出码/输出/JAR 路径/错误信息。

### UI 层（`ui/`）
- `DeployActions` — 七个工具栏操作：添加服务器、添加服务、打包、上传、启动、停止、一键发版。每个操作在后台线程运行，并将输出流式传输到控制台。
- `ServerConfigDialog` / `ServiceConfigDialog` — 使用 `com.intellij.ui.dsl.builder.panel` DSL 的 `DialogWrapper` 对话框。服务器对话框包含测试连接按钮。服务对话框自动从 `MavenProjectsManager` 或磁盘扫描检测 Maven 模块。
- `ServiceTree` — 使用 `ColoredTreeCellRenderer` 的树组件，支持上下文菜单（编辑/删除）和快速搜索。服务器显示为文件夹，服务作为子节点。
- `TabbedConsole` — 每个服务一个 `JBTabs` + `ConsoleView` 标签页。提供 `println()`/`error()`/`info()` 方法，自动去除 ANSI 转义码并调度到 EDT 线程。

### 工具窗口（`toolwindow/`）
- `DeployToolWindowFactory` — 注册工具窗口，图标为 `/icons/rock-plugin.svg`。
- `DeployPanel` — 主布局：工具栏（NORTH），`JBSplitter` 分割器左侧树（22%）右侧控制台（78%）。关闭时释放所有 SSH 连接。

## 关键编码规范

- **UI 组件**：始终使用 `com.intellij.ui` 包下的 JB 系列组件（`JBPanel`、`JBTextField`、`JBPasswordField`、`JBScrollPane`、`JBSplitter`）。禁止使用原生 Swing 组件。布局使用 `com.intellij.ui.dsl.builder.panel` DSL。
- **图标**：系统图标使用 `AllIcons`；自定义图标放在 `icons/` 目录，通过 `EcdsIcons` 引用。
- **线程处理**：所有耗时操作（SSH、Maven 构建）在后台线程执行（`kotlin.concurrent.thread`）。UI 更新通过 `ApplicationManager.getApplication().invokeLater` 调度到事件分发线程。
- **密码安全**：密码绝不序列化到 XML。`ServerConfig.password` 标记为 `@Transient`，`DeploySettings` 通过 `PasswordSafe` 使用以服务器 ID 为键的 `CredentialAttributes` 存储/加载密码。
- **控制台输出**：`TabbedConsole` 在打印前去除 ANSI 转义序列，使用 `ConsoleViewContentType`（NORMAL_OUTPUT、ERROR_OUTPUT、SYSTEM_OUTPUT）实现颜色编码输出。
- **插件描述**：`META-INF/plugin.xml` 声明依赖 `com.intellij.modules.platform`、`com.intellij.java` 和 `org.jetbrains.idea.maven`。

## CI/CD

GitHub Actions 工作流：
- `.github/workflows/build.yml` — 构建插件、运行测试、Plugin Verifier 兼容性检查、创建 Release Draft
- `.github/workflows/release.yml` — 发布到 JetBrains Marketplace

## 国际化

UI 字符串存储在 `messages/MyBundle.properties`（中文）。使用 `MyBundle.message()` 进行国际化。
