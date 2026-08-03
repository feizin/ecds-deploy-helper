# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

ECDS Deploy Helper 是一款 IntelliJ IDEA 插件（Kotlin），用于把 Java 应用的 Maven 打包、SFTP 上传、远程命令执行串成一键发版流水线。基于 IntelliJ Platform SDK 2025.1 开发，使用 sshj 处理 SSH/SFTP。UI 字符串使用中文资源包。

技术栈：Kotlin 2.1.20、IntelliJ Platform SDK 2025.1、sshj 0.38.0、Gradle 9.5.0（IntelliJ Platform Gradle Plugin 2.16.0）。

## 常用命令

- **构建插件**：`./gradlew buildPlugin`（产物在 `build/distributions/*.zip`）
- **运行沙箱 IDE 调试**：`./gradlew runIde`（对应 `.run/Run Plugin.run.xml`）
- **运行全部测试**：`./gradlew check`（对应 `.run/Run Tests.run.xml`）
- **运行单个测试**：`./gradlew test --tests "com.ecds.deploy.YourTest"`
- **验证插件兼容性**：`./gradlew verifyPlugin`（默认验证本地 `/Applications/IntelliJ IDEA.app`，可通过 `-PverifyIdeaPath=<路径>` 或 `gradle.properties` 中的 `verifyIdeaPath` 覆盖）
- **发布到 JetBrains Marketplace**：`./gradlew publishPlugin`
- **获取未发布变更日志**：`./gradlew getChangelog --unreleased --no-header --output-file=<path>`
- **查看当前版本**：`./gradlew properties --property version --quiet --console=plain | tail -n 1 | cut -f2- -d ' '`

发布和签名需要配置 `publishToken`、`signCertificateChain`、`signPrivateKey`、`signPrivateKeyPassword`。CI 通过 GitHub Secrets 注入，本地开发不要把这些敏感值提交到仓库。

## 架构与核心机制

### 配置持久化与密码安全

- `DeploySettings` 是项目级 `PersistentStateComponent`，状态序列化到 `.idea/ecds-deploy.xml`（随项目提交）。
- 可序列化状态在 `DeploySettingsState` 中定义，包含服务器、服务、Maven 配置。
- 服务器密码字段标记为 `@Transient`，不进入 XML；通过 `PasswordSafe` 以服务器 ID 为键单独存取。增删服务器时要同步处理密码条目。

### 部署流水线

- 工具栏 Action 定义在 `DeployActions` 中，除添加服务器/服务外，其余操作都在后台线程执行，并通过 `TabbedConsole` 输出日志。
- `DeployAllAction` 是一键发版入口，顺序为：Maven 打包 → SSH 连接 → 执行停止脚本 → SFTP 上传 JAR → 执行启动命令。任何一步失败都会中断并在控制台输出错误。
- 每个操作都会先 `getOrCreateConsole` 再 `switchTo`/`clear`，确保日志输出到选中服务的标签页。

### SSH 通信与连接复用

- `SshClient` 封装 sshj，提供连接、命令执行（支持 stdout/stderr 流式回调）、递归创建远程目录、SFTP 上传。
- `SshManager` 维护以服务器 ID 为键的连接池，同一服务器多次操作复用连接。
- 连接异常会被映射为用户可读提示（认证失败、超时、连接被拒绝、未知主机等）。
- `DeployPanel.dispose()` 时调用 `SshManager.disconnectAll()` 释放所有连接。

### Maven 构建与产物定位

- `MavenBuildService` 通过 `ProcessBuilder` 调用本地 `mvn`，按以下优先级解析 Maven 主目录：插件配置 > IDEA Maven 设置 > `MAVEN_HOME`/`M2_HOME` > IDEA 捆绑 Maven。
- 构建时把项目 JDK 路径注入 `JAVA_HOME`。
- 优先从 Maven 输出中的 `Building jar:` 解析精确产物路径；解析失败时回退到扫描 `target/` 目录，按大小和 `jarPattern` 选取主 JAR，并支持子模块的 `target/`。
- 找不到可用 Maven 时，会构造详细诊断信息列出已尝试路径和解决方案。

### UI 与工具窗口

- `DeployToolWindowFactory` 注册工具窗口；主界面 `DeployPanel` 使用 `JBSplitter`，左侧为服务树（22%），右侧为标签式控制台。
- `ServiceTree` 以服务器为文件夹节点、服务为叶子节点；选择服务时自动切换/创建对应的控制台标签。
- `TabbedConsole` 基于 `JBTabs` + `ConsoleView`，在 EDT 上输出并去除 ANSI 转义码，使用 `ConsoleViewContentType` 区分 NORMAL/ERROR/SYSTEM 输出。

## 编码约定

- **UI 组件**：必须使用 `com.intellij.ui` 包下的 JB 系列组件（如 `JBPanel`、`JBTextField`、`JBPasswordField`、`JBScrollPane`、`JBSplitter`），禁止使用原生 Swing 组件。
- **布局**：优先使用 `com.intellij.ui.dsl.builder.panel` DSL；面板保留标准边距和分组间距，按钮采用文字 + 图标组合。
- **图标**：系统图标使用 `AllIcons`；自定义图标放在 `icons/` 并通过 `EcdsIcons` 引用。
- **主题适配**：界面需自动适配 IDEA 浅色/深色主题，保持与官方原生插件一致。
- **线程处理**：耗时操作（SSH、Maven 构建）必须在后台线程执行；UI 更新通过 `ApplicationManager.getApplication().invokeLater` 调度到 EDT。
- **密码安全**：密码绝不序列化到 XML，只通过 `PasswordSafe` 存取。

## 发布与 CI/CD

- `.github/workflows/build.yml`：在 push 到 `main` 或 pull request 时构建插件、运行测试、执行 Plugin Verifier 检查，并在非 PR 场景创建 Release Draft。
- `.github/workflows/release.yml`：在 GitHub Release 发布时调用 `publishPlugin`，上传 Release Asset，并在变更日志非空时创建 CHANGELOG 更新 PR。
- 发布到 JetBrains Marketplace 需要 `PUBLISH_TOKEN` 及签名相关 secrets。

## 国际化

UI 字符串集中在 `messages/MyBundle.properties`（中文），代码中通过 `MyBundle.message()` 获取。
