# 仓储作业 WMS（sky-wms）

餐饮集团第八系统：**仓储作业执行系统**（后端 8087，前端 5179，仓库 rep12）。
管仓内实物作业——库位、收货上架、波次拣货、集货、盘点、效期与冻结；
不管库存账与成本（ERP）、不管出仓配送（TMS）、不管账务凭证（财务）。

## 定位与边界（ERP 账 / WMS 作业 / TMS 配送）

| 域 | 系统 | 管什么 | 不管什么 |
|---|---|---|---|
| 账 | ERP（8081） | 批次余额（在库/预留/冻结）、批次成本、移动加权、库存流水、采购收货入账、拣货预留、发货/收货出库记账 | 库位实物位置、作业任务派发 |
| 作业 | **WMS（8087）** | 库位与温区、批次在库位的位置、收货质检、上架推荐与确认、波次组单、拣货路径、集货打包、盘点执行与差异审批、效期预警、批次冻结 | 成本与账务金额、出仓线路与签收 |
| 配送 | TMS（8086） | 排线派车、装车、在途、签收 POD、配送成本 | 仓内拣货与库位 |

防双记口径：批次在库量由 ERP 采购收货/MES 完工入账，WMS 上架完成只确认
实物落库位（ERP 记 PUTAWAY 流水、不重复增账）；WMS 拣货完成只确认下架
（ERP 预留不足时补预留，出库记账仍在 ERP 发货/门店收货确认）；盘点差异
经 WMS 审批后发事件，ERP 按差异调账；批次冻结由 WMS 发起、ERP 同步冻结
可用量。详见 [docs/设计说明.md](docs/设计说明.md) 事件契约节。

## 八系统架构

| 系统 | 仓库 | 后端 | 前端 | 职责 | 与 WMS 的关系 |
|---|---|---|---|---|---|
| 订货 | rep2 | 8080 | 5173 | 门店订货、审批、收货确认 | 出库需求来源（经 ERP 拣货单/出库单）；收货确认仍在订货 |
| ERP | rep3 | 8081 | 5174 | 采购、批次库存账、成本 | 消费 `wms-events` 记账/冻结；收货入账是上架前提 |
| 财务 | rep4 | 8082 | — | 总账、应付、损益 | 不直接消费 WMS 事件，经 ERP 流水/报损结转 |
| 门户 | rep5 | 8083 | 5175 | Keycloak SSO、卡片与待办聚合 | WMS 卡片（warehouse-admin/operator/group-admin/executive-readonly）+ 待办聚合调 8087 |
| MES | rep6 | 8084 | 5176 | 中央厨房生产 | 半成品完工经 ERP 入账后进 WMS 上架/拣货 |
| HR | rep10 | 8085 | 5177 | 人事考勤排班 | 作业员考勤口径引用，不直连 |
| TMS | rep11 | 8086 | 5178 | 配送执行 | 集货完成 `COLLECTION_COMPLETED` 通知 TMS（契约声明，见设计说明） |
| **WMS（本系统）** | **rep12** | **8087** | **5179** | **仓储作业** | — |

rep12 说明：本系统代码仓为预创建的 rep12（rep7 前端实验室、rep8 Java
基础实验室、rep9 算法可视化、rep10 HR、rep11 TMS 之后顺延），本地目录
`~/workspace/sky-wms`；推送目标与分支以集团仓库分配规则为准，本文档
不预设远程地址。

## 技术选型

- Java 17 + Spring Boot 2.7.3 + MyBatis（注解 Mapper）+ Oracle，本地 JWT，
  OIDC 开关默认关（接门户 Keycloak，角色交集、未建档拒绝），Kafka 可选
  默认关、事件走 Outbox（同 MES/HR/TMS 口径）。
- 前端 Vue 3 + Vite + TypeScript（5179，管理端 + PDA/H5 双形态）。
- demo profile 内存仓储+相对日期种子，无数据库可冒烟启动。

## 启动方式

```bash
# 后端（demo 冒烟，无 Oracle/Kafka，重启重置）
mvn spring-boot:run -Dspring-boot.run.profiles=demo   # 8087
# 前端
cd frontend && npm install && npm run dev             # 5179，/api 代理到 8087
```

Oracle 模式：先执行 [docs/schema.sql](docs/schema.sql) 建表+种子要点，
再注入环境变量（密钥不进仓库）：

```bash
export WMS_DB_URL=jdbc:oracle:thin:@localhost:1521/FREEPDB1
export WMS_DB_USERNAME=sky_wms WMS_DB_PASSWORD=<口令>
export WMS_JWT_SECRET=<长随机串>            # 缺省/过短拒绝启动（demo 除外）
# 可选：WMS_PORT=8087（默认）
# 可选：WMS_ADMIN_USERNAME/WMS_ADMIN_PASSWORD 首次初始化管理员
mvn spring-boot:run
```

OIDC（集团统一登录，默认关，与本地账密并行）：

```bash
export WMS_OIDC_ENABLED=true
export WMS_OIDC_ISSUER_URI=http://localhost:8180/auth/realms/sky-group
# WMS_OIDC_CLIENT_ID 默认 wms；WMS_OIDC_JWKS_URI 为空按 issuer 推导；
# WMS_OIDC_AUDIENCE 为空不校验 aud（门户 portal client 已加 audience-wms）
```

角色映射：`warehouse-admin`/`group-admin`→本地 ADMIN（仓储管理员）、
`operator`→OPERATOR（作业员，复用既有现场作业角色）、`viewer`/`readonly`
→VIEWER（只读）；有效角色 = 本地 ∩ 令牌，未建档拒绝。既有 ERP 角色
`warehouse` 不映射、不自动扩权进 WMS。Keycloak realm 增量（wms client、
warehouse-admin 角色、演示用户 warehouse.admin）见 sky-portal README
「WMS 接入增量」；存量 realm 须删卷重导或管理台手动补。

Kafka（默认关；关时 Outbox 只落库、入站走模拟入口同一处理链）：

```bash
export WMS_KAFKA_ENABLED=true
export WMS_KAFKA_BOOTSTRAP=localhost:9092
# topic 可改：WMS_KAFKA_WMS_TOPIC=wms-events（出站）
#             入站消费 inventory-events/production-events/requisition-events/supplier-events（见文末联动补强）
# 作业参数：WMS_WAVE_MAX_ORDERS=10 WMS_EXPIRY_WARN_DAYS=7 WMS_WHOLE_CASE_THRESHOLD=24
```

ERP 侧消费开关：`ERP_KAFKA_ENABLED=true` 总开关 +
`ERP_WMS_KAFKA_ENABLED`（默认开）/`ERP_WMS_TOPIC=wms-events`；
Kafka 关时 ERP 管理员可用模拟事件入口投递同一处理链（见设计说明）。

## 演示账号（上线必改/删除）

本地演示账号口令均为 `Wms@123456`：`admin`（仓储管理员）/
`operator`（作业员）/ `viewer`（只读）。
门户统一登录演示：`warehouse.admin / Demo@12345`（warehouse-admin）、
`operator / Demo@12345`（operator，MES+WMS）、`admin / Demo@12345`
（group-admin）、`executive / Demo@12345`（executive-readonly，只读卡片；
WMS 本地须预置同名只读档案，见设计说明遗留）。

## 演示闭环

1. ERP 采购收货入账（批次进中央仓账）→ WMS 入库单收货质检 → 上架推荐
   （温区/ABC/同品集中）→ operator 上架确认 → 发 `PUTAWAY_COMPLETED`，
   ERP 记 PUTAWAY 流水（不重复增账）；越库单收货直转集货发
   `COLLECTION_COMPLETED`。
2. 门店订货审批 → ERP FEFO 预留生成拣货单 → WMS 出库单组波次
   （线路+时段分组）→ 下发拣货任务（路径优化排序）→ 拣货确认/缺货
   登记 → 打包集货 → 发 `PICKING_COMPLETED` + `COLLECTION_COMPLETED`，
   ERP 补预留差额（出库记账在发货/收货确认），TMS 接集货通知排车。
3. 效期预警（临期/过期批次）→ 冻结处置发 `BATCH_FROZEN`，ERP 同步
   冻结可用量，FEFO 分配自动跳过。
4. 盘点单创建（全仓/分区/循环）→ 录入实盘 → 差异待审 → admin 审批
   → 发 `STOCKTAKE_DIFF`，ERP 按已审批差异调账记 ADJUST 流水。
5. 门户登录看 WMS 卡片与待办（待上架/波次待拣/盘点差异待审/效期预警）；
   WMS 未启动时门户只降级 WMS 一项，其余系统待办正常。

## 文档

- [设计说明](docs/设计说明.md)：库位编码、上架策略、波次与拣货路径、
  FEFO、盘点、状态机、事件契约、权限、遗留
- [schema.sql](docs/schema.sql)：Oracle 建表与种子要点（与后端 Mapper
  表名/列名对齐）


## 八系统联动补强（2026-12-27，本地）

- **入站改消费现有事件**（不再订阅 inbound-events/outbound-events）：
  ERP `inventory-events` 的 `PURCHASE_RECEIVED`、MES `production-events` 的
  `WORK_ORDER_COMPLETED` 生成入库任务；订货 `requisition-events` 的
  `REQUISITION_APPROVED` 生成出库单并立即组波次下发拣货指令；
  `supplier-events` 的 `ASN_CREATED` 生成 `PREORDER` 收货预告/预约单
  （带 supplierCode/poNumber/预计到货/lines 批次效期）。
  无关事件（LOW_STOCK/REQUISITION_SHIPPED 等）登记 IGNORED 直接忽略，不进异常队列。
- **统一信封**：顶层 `eventId/contractVersion/eventType/aggregateId/aggregateVersion/occurredAt/payload`，
  消费兼容 payload 旧位置；缺 eventId 确定性派生、无聚合键拒绝入异常、禁止随机；
  幂等先登记 processed_event 唯一键（PROCESSING）再处理，FAILED 可重投。
- **作业事件明细化**：`PUTAWAY_COMPLETED`/`PICKING_COMPLETED` 带行级明细
  （物料/批次/数量/库位）；新增 `BATCH_UNFROZEN`（与 BATCH_FROZEN 同为明细结构）；
  `COLLECTION_COMPLETED` 按出库单逐单发布，payload 顶层带 storeCode 与
  sourceRef/requisitionNumber/outboundCode 配送单关联键、totalQty/totalWeightKg/zones，供 TMS 建单。
- **可靠性**：Kafka ack-mode manual；Outbox 分区键改 aggregateId；发布指数退避封顶、
  超限 DEAD 死信、`POST /api/integration/outbox/{id}/replay` 重放；解析失败入异常队列；
  异常每 5 分钟自动重试（退避+上限）；`GET /api/integration/health/backlog` 积压健康端点。
- **建库**：存量库执行 `docs/linkage-schema.sql`（入库单 ASN 字段、出库单来源关联、
  Outbox 聚合/退避列、processed_event 状态列、异常退避列）。
