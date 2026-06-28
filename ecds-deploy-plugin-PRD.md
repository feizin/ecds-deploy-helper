# ECDS Deploy Helper - 产品需求文档 (PRD)

## 1. 产品概述

### 1.1 产品名称
**ECDS Deploy Helper**

### 1.2 产品定位
一款专为 Java 开发者设计的 JetBrains IDEA 插件，用于简化应用程序部署流程，实现从 Maven 构建到服务上线的一键式操作。

### 1.3 目标用户
- Java 后端开发人员
- 运维工程师
- 需要频繁部署 Java 应用的技术人员

### 1.4 核心价值
- **提升效率**: 将手动打包、上传、重启流程自动化，大幅缩短部署时间
- **减少错误**: 避免手动操作导致的遗漏或错误
- **统一流程**: 规范化部署操作，降低新人上手成本
- **实时监控**: 在 IDE 内直接查看构建和部署日志

### 1.5 插件信息
| 属性 | 值 |
|------|-----|
| 插件 ID | `com.ecds.deploy.helper` |
| 当前版本 | `0.1.0` |
| 开发语言 | Kotlin 2.1.20 |
| 构建工具 | Gradle 9.5.0 + IntelliJ Platform Gradle Plugin 2.16.0 |
| SSH 库 | sshj 0.38.0 |
| 最低兼容 IDE | IntelliJ IDEA 2025.1 |
| 发布渠道 | JetBrains Marketplace (Stable) |

---

## 2. 用户场景

### 2.1 典型使用场景

#### 场景 1: 日常发版
**用户故事**: 作为开发人员，我完成代码修改后，希望快速将新版本部署到测试环境进行验证。

**操作流程**:
1. 在 IDEA 中选中目标服务，点击「一键发版」按钮
2. 插件自动执行 Maven 构建（`clean package -DskipTests`）
3. 构建完成后自动连接 SSH 并上传 JAR 包到服务器
4. 自动执行停止脚本（如 `stop.sh`）
5. 自动执行启动命令（如 `start.sh`），日志实时输出到控制台

**预期结果**: 从点击按钮到服务启动完成，全程自动化，开发者可以继续编写其他代码。

#### 场景 2: 多服务部署
**用户故事**: 作为开发者，需要同时维护多个微服务，希望分别管理各服务的部署配置。

**操作流程**:
1. 在插件树形列表中查看所有已配置的服务
2. 分别对每个服务执行打包、上传、启动、停止等操作
3. 通过 Tab 切换不同服务的控制台日志
4. 一键发版仅需选中目标服务即可

**预期结果**: 每个服务独立配置、独立部署，互不干扰。

---

## 3. 功能需求

### 3.1 核心功能

#### 3.1.1 Maven 构建管理 ✅ 已实现
**功能描述**: 在 IDEA 内触发本地 Maven 构建，生成可部署的 JAR 包。

**已实现功能点**:
- 支持执行 Maven `clean package -DskipTests` 命令
- 实时显示构建日志到控制台
- 构建结果判断（成功/失败）
- 自动识别构建产物路径（从 Maven 日志中解析 `Building jar:` 输出）
- 支持多模块项目（扫描子模块 target 目录）
- 支持 IDEA 内置 Maven、系统 MAVEN_HOME/M2_HOME、环境变量
- 自动过滤 sources.jar、javadoc.jar、original-*.jar
- JAR 文件按大小排序，取最大文件作为产物

**优先级**: P0 (必须)

#### 3.1.2 SSH 连接管理 ✅ 已实现
**功能描述**: 管理与远程服务器的 SSH 连接，支持安全的远程操作。

**已实现功能点**:
- 支持密码认证方式
- 基于 sshj 库，连接复用（SshManager 连接池）
- 连接超时设置（10s 连接超时，30s 默认超时）
- 连接状态检测（isConnected）
- 连接错误信息缓存（lastError）
- 支持断开单个连接和全部连接

**优先级**: P0 (必须)

#### 3.1.3 文件上传功能 ✅ 已实现
**功能描述**: 将本地构建产物上传到远程服务器。

**已实现功能点**:
- 通过 sshj SFTP 上传文件
- 自动创建远程目录（`mkdir -p`）
- 上传字节数统计
- 支持覆盖已有文件

**优先级**: P0 (必须)

#### 3.1.4 远程命令执行 ✅ 已实现
**功能描述**: 在远程服务器上执行 Shell 命令，用于启动、停止服务等操作。

**已实现功能点**:
- 执行自定义 Shell 脚本
- 支持执行停止脚本（如 `stop.sh`）
- 支持执行启动命令（如 `start.sh`）
- stdout/stderr 实时输出到控制台
- 命令执行超时设置（支持 `timeoutSeconds=0` 表示无限等待）
- 支持工作目录切换（`cd <dir> && <command>`）
- 命令执行结果返回（exitCode、stdout、stderr、success）

**优先级**: P0 (必须)

#### 3.1.5 实时日志查看 ✅ 已实现
**功能描述**: 在 IDEA 中实时查看构建和部署日志。

**已实现功能点**:
- 使用 IDEA ConsoleView 展示日志
- 支持多服务 Tab 切换（JBTabs）
- 日志类型区分（NORMAL_OUTPUT、ERROR_OUTPUT、SYSTEM_OUTPUT）
- 每个 Tab 支持独立关闭
- 日志清屏功能
- ANSI 转义序列自动过滤

**优先级**: P1 (重要)

#### 3.1.6 多环境支持 ✅ 已实现
**功能描述**: 支持配置多个部署环境，方便在不同环境间切换。

**已实现功能点**:
- 服务器支持环境标签（DEV / SIT / UAT）
- 按环境筛选服务器
- 服务树按「服务器 → 服务」二级结构展示

**优先级**: P0 (必须)

#### 3.1.7 多服务管理 ✅ 已实现
**功能描述**: 支持管理多个服务的部署配置。

**已实现功能点**:
- 支持配置多个服务
- 每个服务独立配置部署参数
- 服务列表树形展示（服务器 → 服务）
- 右键菜单支持编辑、删除服务
- 支持快速搜索（TreeSpeedSearch）

**优先级**: P0 (必须)

#### 3.1.8 一键发版 ✅ 已实现
**功能描述**: 打包 → 连接 → 停止 → 上传 → 启动，五步流水线自动完成。

**已实现功能点**:
- 五步流水线顺序执行
- 每步状态实时输出到控制台
- 任意步骤失败自动中断并提示
- 支持文件大小格式化显示（B/KB/MB/GB）

**优先级**: P0 (必须)

### 3.2 辅助功能

#### 3.2.1 配置管理 ✅ 已实现
**功能描述**: 管理插件的各种配置参数。

**已实现功能点**:
- 服务器配置（IP、端口、用户名、密码、环境标签）
- 服务配置（服务名、关联服务器、部署路径、启动命令、停止脚本、JAR 匹配模式、POM 路径）
- Maven 配置（Maven Home、默认命令、构建目录）
- 配置持久化存储（`ecds-deploy.xml`，基于 IntelliJ PersistentStateComponent）
- 配置对话框表单验证

**优先级**: P0 (必须)

#### 3.2.2 密码安全存储 ✅ 已实现
**功能描述**: SSH 密码加密存储。

**已实现功能点**:
- 使用 IDEA 内置 PasswordSafe 加密存储 SSH 密码
- 密码字段标记 `@Transient`，不会序列化到 XML 配置文件
- 加载配置时自动从 PasswordSafe 恢复密码

**优先级**: P0 (必须)

#### 3.2.3 操作历史 ⏳ 未实现
**功能描述**: 记录用户的部署操作历史。

**功能点**:
- 记录每次部署的时间、环境、服务、结果
- 历史记录查看
- 历史记录搜索
- 历史记录导出

**优先级**: P2 (可选)

---

## 4. 非功能需求

### 4.1 性能要求
- 插件启动时间 < 3 秒
- 配置加载时间 < 1 秒
- 文件上传速度取决于网络
- 日志延迟 < 2 秒

### 4.2 可靠性要求
- SSH 连接稳定性
- 文件上传成功率
- 命令执行成功率
- 插件崩溃率低

### 4.3 安全性要求
- SSH 密码使用 IDEA PasswordSafe 加密存储 ✅
- 密码字段 @Transient 不序列化到 XML ✅
- 支持 SSH 密钥认证（未来版本）
- 操作日志审计（未来版本）

### 4.4 兼容性要求
- 支持 IDEA 2025.1 及以上版本
- 支持 Windows、macOS、Linux 操作系统
- 支持 Java 17 及以上版本
- 支持 Maven 3.6 及以上版本

### 4.5 可用性要求
- 界面简洁直观，JB 系列组件
- 操作步骤少，一键完成核心流程
- 错误提示清晰明确
- 支持快捷键操作
- 自动适配浅色/深色主题

---

## 5. 技术方案

### 5.1 技术栈

| 层级 | 技术 |
|------|------|
| 开发语言 | Kotlin 2.1.20 |
| 平台框架 | IntelliJ Platform SDK 2025.1 |
| 构建工具 | Gradle 9.5.0 + IntelliJ Platform Gradle Plugin 2.16.0 |
| SSH 库 | sshj 0.38.0 |
| UI 框架 | IntelliJ UI DSL (JB 系列组件) |
| 配置存储 | PersistentStateComponent + PasswordSafe |
| 控制台 | ConsoleView (TextConsoleBuilderFactory) |
| 标签页 | JBTabs (JBTabsImpl) |

### 5.2 架构设计

#### 整体架构
```
┌─────────────────────────────────────────────────────────────┐
│                    ECDS Deploy Helper                       │
├─────────────────────────────────────────────────────────────┤
│  UI Layer                                                   │
│  ├── DeployToolWindowFactory (工具窗口入口)                  │
│  ├── DeployPanel (主面板: 工具栏 + 分割器 + 树 + 控制台)      │
│  ├── ServiceTree (服务树形列表, 右键菜单, 快速搜索)           │
│  ├── TabbedConsole (标签式控制台, JBTabs + ConsoleView)      │
│  ├── DeployActions (7 个操作 Action: 添加/刷新/打包/上传/     │
│  │                  启动/停止/一键发版)                       │
│  ├── ServerConfigDialog (服务器配置对话框)                    │
│  └── ServiceConfigDialog (服务配置对话框)                     │
├─────────────────────────────────────────────────────────────┤
│  Service Layer                                              │
│  ├── MavenBuildService (本地 Maven 构建)                     │
│  ├── SshManager (SSH 连接池管理, 单例)                       │
│  └── SshClient (sshj 封装: 连接/命令执行/文件上传)            │
├─────────────────────────────────────────────────────────────┤
│  Data Layer                                                 │
│  ├── DeploySettings (核心配置管理器, PersistentStateComponent)│
│  ├── DeploySettingsState (XML 序列化状态)                    │
│  ├── ServerConfig (服务器配置, @Transient password)           │
│  ├── ServiceConfig (服务配置)                                │
│  ├── MavenConfig (Maven 配置)                                │
│  └── BuildResult (构建结果)                                  │
├─────────────────────────────────────────────────────────────┤
│  External Libraries                                         │
│  ├── sshj (SSH/SFTP)                                        │
│  └── IntelliJ Platform API                                  │
└─────────────────────────────────────────────────────────────┘
```

### 5.3 项目结构
```
src/main/kotlin/com/ecds/deploy/
├── config/                    # 配置持久化层
│   ├── DeploySettings.kt           # 核心配置管理器 (@Service + @State)
│   ├── DeploySettingsState.kt      # XML 序列化状态
│   ├── ServerConfig.kt             # 服务器配置 (@Tag, @Transient password)
│   ├── ServiceConfig.kt            # 服务配置 (含 jarPattern, pomPath)
│   └── MavenConfig.kt              # Maven 配置
├── ssh/                       # SSH 通信层
│   ├── SshClient.kt                # sshj 封装 (connect/executeCommand/uploadFile)
│   └── SshManager.kt               # 连接池管理 (object 单例)
├── maven/                     # Maven 构建层
│   ├── MavenBuildService.kt        # 本地 Maven 构建 (多模块支持)
│   └── BuildResult.kt              # 构建结果 (success/exitCode/jarPath/output)
├── ui/                        # UI 层
│   ├── tree/
│   │   ├── ServiceTree.kt          # 服务树 (JTree + 右键菜单 + SpeedSearch)
│   │   └── TreeNodeData.kt         # 树节点数据 (ServerNode/ServiceNode)
│   ├── panel/
│   │   └── TabbedConsole.kt        # 标签式控制台 (JBTabs + ConsoleView)
│   ├── dialog/
│   │   ├── ServerConfigDialog.kt   # 服务器配置对话框
│   │   └── ServiceConfigDialog.kt  # 服务配置对话框
│   └── action/
│       └── DeployActions.kt        # 7 个操作 Action
├── toolwindow/                # 工具窗口
│   ├── DeployToolWindowFactory.kt  # 工具窗口工厂
│   └── DeployPanel.kt              # 主面板布局
├── icons/
│   └── EcdsIcons.kt                # 自定义图标
└── MyBundle.kt                # 国际化
```

### 5.4 数据模型

#### ServerConfig (服务器配置)
```kotlin
@Tag("server")
data class ServerConfig(
    @Attribute var id: String,          // UUID
    @Attribute var name: String,        // 服务器名称
    @Attribute var host: String,        // 主机地址
    @Attribute var port: Int = 22,      // SSH 端口
    @Attribute var username: String,    // 用户名
    @Transient var password: String,    // 密码 (不序列化到 XML, 使用 PasswordSafe)
    @Attribute var environment: String  // 环境标签: DEV / SIT / UAT
)
```

#### ServiceConfig (服务配置)
```kotlin
@Tag("service")
data class ServiceConfig(
    @Attribute var id: String,            // UUID
    @Attribute var name: String,          // 服务名称 (对应 Maven 模块)
    @Attribute var serverId: String,      // 关联服务器 ID
    @Attribute var deployPath: String,    // 部署路径: /app/services/xxx
    @Attribute var startCommand: String,  // 启动命令: start.sh
    @Attribute var stopScript: String,    // 停止脚本: stop.sh
    @Attribute var jarPattern: String,    // JAR 匹配模式: *.jar
    @Attribute var pomPath: String        // POM 文件路径: pom.xml
)
```

#### MavenConfig (Maven 配置)
```kotlin
@Tag("maven")
data class MavenConfig(
    @Attribute var mavenHome: String? = null,          // Maven 安装路径
    @Attribute var defaultCommand: String = "clean package -DskipTests",
    @Attribute var buildDirectory: String = "target"
)
```

#### BuildResult (构建结果)
```kotlin
data class BuildResult(
    val success: Boolean,
    val exitCode: Int,
    val output: String,
    val jarPath: String?,
    val errorMessage: String?
)
```

### 5.5 界面布局
```
┌─────────────────────────────────────────────────────────────┐
│  [添加▾] [刷新] │ [打包] [上传] [启动] [停止] │ [一键发版]   │  ← ActionToolbar
├──────────────────────┬──────────────────────────────────────┤
│                      │  [服务A] [服务B] [×]                 │  ← JBTabs
│   📁 服务器A         │  ─────────────────────────────────── │
│   ├── 📄 服务A       │  [INFO] 开始打包服务: bop-server     │
│   ├── 📄 服务B       │  [INFO] 执行命令: mvn clean package  │
│   📁 服务器B         │  [INFO] 打包成功: /path/to/app.jar   │
│   └── 📄 服务C       │  [INFO] [2/5] 连接服务器...          │
│                      │  [INFO] [4/5] 上传成功 (45.2 MB)     │
│  (ServiceTree)       │  (ConsoleView)                       │
│                      │                                      │
└──────────────────────┴──────────────────────────────────────┘
```

---

## 6. 实施状态

### 6.1 当前版本 v0.1.0 — MVP

| 功能 | 状态 | 说明 |
|------|------|------|
| Maven 构建管理 | ✅ 完成 | 支持多模块、自动识别产物 |
| SSH 连接管理 | ✅ 完成 | 密码认证、连接池复用 |
| SFTP 文件上传 | ✅ 完成 | 自动创建目录、字节统计 |
| 远程命令执行 | ✅ 完成 | 启动/停止脚本、实时输出 |
| 实时日志查看 | ✅ 完成 | ConsoleView + JBTabs |
| 多环境支持 | ✅ 完成 | DEV/SIT/UAT 标签 |
| 多服务管理 | ✅ 完成 | 树形列表 + 右键菜单 |
| 一键发版 | ✅ 完成 | 五步流水线 |
| 密码安全存储 | ✅ 完成 | PasswordSafe + @Transient |
| 配置持久化 | ✅ 完成 | PersistentStateComponent |
| 插件签名发布 | ✅ 完成 | 已发布到 JetBrains Marketplace |
| 操作历史 | ⏳ 未实现 | P2 优先级 |
| SSH 密钥认证 | ⏳ 未实现 | 后续版本 |
| Gradle 项目支持 | ⏳ 未实现 | 后续版本 |
| 批量部署 | ⏳ 未实现 | 后续版本 |

### 6.2 里程碑

| 版本 | 日期 | 内容 |
|------|------|------|
| v0.1.0 | 2026-06-14 | MVP 版本，基础功能实现，已发布到 JetBrains Marketplace |
| v0.2.0 | 计划中 | SSH 密钥认证、Gradle 项目支持、操作历史 |
| v1.0.0 | 计划中 | 批量部署、完善错误处理、完整文档 |

---

## 7. 风险评估

### 7.1 技术风险
- **SSH 连接稳定性**: 不同服务器环境可能导致连接问题
  - 解决方案: 实现重试机制，提供详细错误信息
- **Maven 版本兼容性**: 不同项目可能使用不同 Maven 版本
  - 解决方案: 支持 IDEA 内置 Maven、系统 MAVEN_HOME/M2_HOME 多级回退
- **IDEA 版本兼容性**: 不同 IDEA 版本 API 可能有差异
  - 解决方案: 明确支持的版本范围，做好兼容测试

### 7.2 使用风险
- **密码安全**: SSH 密码存储可能存在安全隐患
  - 解决方案: 使用 IDEA PasswordSafe 加密存储，@Transient 不序列化 ✅
- **误操作风险**: 可能误操作导致服务中断
  - 解决方案: 添加确认对话框，操作日志记录

---

## 8. 成功指标

### 8.1 效率提升
- 部署时间缩短
- 减少手动操作步骤

### 8.2 质量提升
- 部署失败率降低
- 人为操作错误减少

### 8.3 用户满意度
- 用户学习成本低
- 界面直观易用

---

## 9. 附录

### 9.1 术语表
| 术语 | 说明 |
|------|------|
| Maven | Java 项目的构建工具 |
| SSH | 安全外壳协议，用于远程服务器连接 |
| SFTP | SSH 文件传输协议 |
| JAR | Java 归档文件，Java 应用的打包格式 |
| Tool Window | IDEA 的工具窗口，用于显示插件界面 |
| ConsoleView | IDEA 内置的控制台视图组件 |
| JBTabs | IDEA 内置的标签页组件 |
| sshj | 现代 Java SSH 库，支持 SSH/SFTP/SCP 等协议 |
| PasswordSafe | IDEA 内置的密码加密存储服务 |
| PersistentStateComponent | IDEA 持久化状态组件接口 |
| @Transient | 标记字段不参与 XML 序列化 |

### 9.2 参考文档
- IntelliJ Platform SDK 官方文档
- IntelliJ Platform Plugin Template
- sshj 库文档: https://github.com/hierynomus/sshj
- Maven 官方文档

### 9.3 版本历史
| 版本 | 日期 | 说明 |
|------|------|------|
| v1.0 | 2026-06-13 | 初版 PRD，产品名称 "IDEA Deploy Helper" |
| v1.1 | 2026-06-13 | 移除紧急回滚场景，简化用户场景 |
| v1.2 | 2026-06-14 | 移除通知提醒功能，保留日志监看方式 |
| v1.3 | 2026-06-14 | 更新日志实现方式，使用 ConsoleView + SSH 输出流 |
| v1.4 | 2026-06-14 | 技术栈更新：Kotlin + sshj |
| v2.0 | 2026-06-25 | 对齐实际实现：产品名改为 ECDS Deploy Helper，更新架构、数据模型、实施状态 |

---

**文档信息**
- 文档版本: v2.0
- 创建日期: 2026-06-13
- 更新日期: 2026-06-25
- 状态: 已完成 MVP (v0.1.0 已发布到 JetBrains Marketplace)