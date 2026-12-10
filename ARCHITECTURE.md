# CampusLedger 架构（前后端分离）

```
:app   Compose 原生 UI（自建设计系统，不用 Material）  ── 只依赖 :core 的接口
:data  Room 实现 :core 的 Repository 接口（Android library）
:core  纯 Kotlin/JVM：领域模型、仓库接口、业务逻辑（汇率/周期订阅/去重/Agent 隐私网关）
:importers  各来源解析器（支付宝/微信/HUST/通知），实现 core 的 ImportSource
:agent      Agent 隐私网关，实现授权/脱敏/预算/审计
```

铁律：
- `:core` 不得依赖 Android/Compose/Room；可被 CLI、服务端、MCP 单独复用。
- `:app` 不得 import `:data` 的类型，除 `AppGraph`（组装根）外；UI 只见 `:core` 接口。
- `:importers`、`:agent` 同为纯 JVM，只依赖 `:core` 的端口（ImportSource、AuditLog、RateProvider、Clock），彼此之间不得互相依赖。
- 金额一律整数最小单位 + 币种；每笔流水保存汇率快照。
- Agent 只能经 `:core` 的 AgentGateway 访问账本，网关统一做授权、脱敏、预算与审计。
