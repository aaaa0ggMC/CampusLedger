# CampusLedger

> [!WARNING]
> **Work In Progress (WIP)** — 本项目目前处于早期实验与快速原型阶段，**后续可能不定期停更或不再维护**。请勿直接用于重要生产账务数据，建议随时自行备份。

一款面向校园与个人多币种记账的 Android 原生应用（Kotlin + Jetpack Compose），采用实时毛玻璃（Glassmorphism）视觉风格，内置隐私分级网关与基于 **JetBrains Koog** 的多端点 AI 账本助手。

## 界面预览

| 流水日历 | 支出统计 | 快速记一笔 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01_ledger_calendar.png" width="240" alt="流水日历" /> | <img src="docs/screenshots/02_ledger_stats.png" width="240" alt="支出统计" /> | <img src="docs/screenshots/03_entry.png" width="240" alt="记一笔" /> |

| 周期订阅 | AI 账本助手 | 我的与设置 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/04_subscriptions.png" width="240" alt="周期订阅" /> | <img src="docs/screenshots/05_ai_chat.png" width="240" alt="AI 助手" /> | <img src="docs/screenshots/06_me.png" width="240" alt="我的" /> |

## 核心特性

- **纯 Compose 原生设计系统（零 Material 3）**
  - 基于 [Haze](https://github.com/chrisbanes/haze) 的实时 GPU 背景高斯模糊毛玻璃卡片与悬浮胶囊底栏。
  - 自绘圆角矢量图标体系、连续横向卷轴切换（`HorizontalPager`）、自适应屏幕字号与浅/深色风景壁纸。
- **多账本 & 多币种实时换算**
  - 支持多账本独立本位币（CNY / USD / EUR / JPY / HKD / GBP / KRW / SGD）、日历视图与分类统计切换。
  - 独立周期订阅管理 Tab，支持到期自动补记与暂停/恢复。
- **多源账单导入**
  - 支持支付宝 CSV、微信支付 XLSX 本地解析与去重入库。
  - 内置 HUST 校园卡 CAS 登录（含 2FA 与 Android Keystore 加密会话持久化）及流水同步。
- **隐私优先的 AI 账本助手（JetBrains Koog）**
  - 支持 **OpenAI（及所有兼容中转/本地端点）**、**Anthropic**、**Google Gemini**。
  - 自动探测 `/v1/models` 模型列表，支持逐项 / `JSONObject` 双模式自定义 Headers（默认隐藏敏感值并加密存储），并信任 Android **System + User CA** 证书。
  - 所有 AI 工具调用强制经由 `AgentGateway` 隐私网关，受授权范围、脱敏等级、金额精度、查询预算与审计日志约束。
  - 支持持久化多会话（Sessions）、消息流内嵌可展开 Tool-Use 卡片、长按复制（Markdown / 纯文本）与原生 Compose Markdown 渲染（含 GFM 表格与代码块）。

## 模块结构

```text
CampusLedger/
├── core/        # 纯 Kotlin 领域模型与仓储接口（无 Android/Compose 依赖）
├── data/        # Room 持久化、汇率缓存、周期订阅物化、Android Keystore SafeStorage
├── importers/   # 支付宝 CSV、微信 XLSX、HUST 校园卡导入器
├── agent/       # AgentGateway 隐私网关 + JetBrains Koog 多端点 Agent Loop
└── app/         # Jetpack Compose UI 与依赖组装根（AppGraph）
```

## 构建与测试

环境要求：JDK 17+、Android SDK (API 36)。

```bash
# 运行全部模块单元测试
./gradlew test

# 构建 Debug APK
./gradlew :app:assembleDebug
```

## 免责声明

- 截图中的所有账单、订阅与对话数据均为测试生成的 Mock 数据。
- 项目仍在 WIP 阶段且可能随时停止维护，欢迎自行 Fork 修改。
