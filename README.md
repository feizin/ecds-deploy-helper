# ECDS Deploy Helper

一款用于简化 Java 应用部署流程的 IntelliJ IDEA 插件，实现从 Maven 打包到远程服务器部署的一键发版。

## 功能特性

- **Maven 构建** — 调用本地 Maven 打包，自动识别 target 目录产物（支持多模块项目）
- **SSH 连接管理** — 基于 sshj 库，支持密码认证，连接复用
- **SFTP 文件上传** — 自动创建远程目录，上传 JAR 构建产物
- **远程命令执行** — 支持启动/停止脚本执行，实时输出日志到控制台
- **一键发版** — 打包 → 连接 → 停止 → 上传 → 启动，五步流水线自动完成
- **多环境支持** — 服务器支持 DEV / SIT / UAT 环境标签
- **密码安全存储** — 使用 IDEA 内置 PasswordSafe 加密存储 SSH 密码

## 界面布局

```
┌─────────────────────────────────────────────────────┐
│  [添加] [打包] [上传] [启动] [停止] [一键发版]      │  ← 工具栏
├────────────────────┬────────────────────────────────┤
│                    │                                │
│   服务器           │   服务控制台 (Tabbed)          │
│   ├── 服务A        │   ─────────────────────        │
│   └── 服务B        │   日志输出...                  │
│                    │                                │
│  (服务树)          │  (ConsoleView)                 │
│                    │                                │
└────────────────────┴────────────────────────────────┘
```

## 使用流程

1. **配置服务器** — 点击工具栏「添加」→「添加服务器」，填写主机、端口、用户名、密码
2. **配置服务** — 点击「添加服务」，选择 Maven 模块、关联服务器、填写部署路径和启停命令
3. **一键发版** — 选中服务，点击工具栏「一键发版」按钮，自动完成全流程

## 技术栈

| 层级 | 技术 |
|------|------|
| 语言 | Kotlin 2.1.20 |
| 平台 | IntelliJ Platform SDK 2025.1 |
| SSH 库 | sshj 0.38.0 |
| 构建工具 | Gradle 9.5.0 |

## 项目结构

```
src/main/kotlin/com/ecds/deploy/
├── config/              # 配置持久化层
│   ├── DeploySettings.kt          # 核心配置管理器 (PersistentStateComponent)
│   ├── DeploySettingsState.kt       # XML 序列化状态
│   ├── ServerConfig.kt              # 服务器配置
│   ├── ServiceConfig.kt             # 服务配置
│   └── MavenConfig.kt               # Maven 配置
├── ssh/                 # SSH 通信层
│   ├── SshClient.kt                 # sshj 封装 (连接/命令/上传)
│   └── SshManager.kt                # 连接池管理
├── maven/               # Maven 构建层
│   ├── MavenBuildService.kt         # 本地 Maven 构建
│   └── BuildResult.kt               # 构建结果
├── ui/                  # UI 层
│   ├── tree/
│   │   ├── ServiceTree.kt           # 服务树组件
│   │   └── TreeNodeData.kt          # 树节点数据
│   ├── panel/
│   │   └── TabbedConsole.kt         # 标签式控制台 (JBTabs + ConsoleView)
│   ├── dialog/
│   │   ├── ServerConfigDialog.kt    # 服务器配置对话框
│   │   └── ServiceConfigDialog.kt   # 服务配置对话框
│   └── action/
│       └── DeployActions.kt         # 7 个操作 Action
├── toolwindow/          # 工具窗口
│   ├── DeployToolWindowFactory.kt   # 工具窗口工厂
│   └── DeployPanel.kt               # 主面板 (工具栏 + 分割器 + 树 + 控制台)
├── icons/
│   └── EcdsIcons.kt                 # 自定义图标
└── MyBundle.kt          # 国际化
```

## 构建与运行

```bash
# 构建插件
./gradlew buildPlugin

# 运行 IDE 调试
./gradlew runIde

# 运行测试
./gradlew check

# 验证插件兼容性
./gradlew verifyPlugin
```

本地验证时，可在 `gradle-local.properties` 中通过 `verifyIdeaPath` 指定 IDE 安装路径；未配置时会验证 IntelliJ Platform Gradle Plugin 推荐的 IDE。GitHub Actions 不依赖开发者本机路径。

## 发布

```bash
# 发布到 JetBrains Marketplace
./gradlew publishPlugin
```

本地发布敏感信息放在 `gradle-local.properties`，该文件已被 `.gitignore` 忽略，不要写入受 Git 跟踪的 `gradle.properties`。

可参考 `gradle-local.properties.example` 创建本地文件，并配置：

- `publishToken` — JetBrains Marketplace 发布令牌
- `signPrivateKeyPassword` — 私钥密码

签名证书链和私钥默认分别读取本地 `chain.crt`、`private.pem`；也可以在 `gradle-local.properties` 中通过 `signCertificateChain`、`signPrivateKey` 直接配置。

GitHub Release 发布时，构建脚本会读取仓库 Secrets 注入的 `PUBLISH_TOKEN`、`CERTIFICATE_CHAIN`、`PRIVATE_KEY`、`PRIVATE_KEY_PASSWORD` 环境变量。

## CI/CD

项目已配置 GitHub Actions 工作流：

- **Build** — 构建插件、运行测试、Plugin Verifier 兼容性检查、创建 Release Draft
- **Release** — 发布到 JetBrains Marketplace、上传 Release Asset

## 许可证

[Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)
