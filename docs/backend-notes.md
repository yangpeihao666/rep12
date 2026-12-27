# WMS 后端说明

定位：管库位与作业，不管库存账成本（ERP）、不管配送（TMS）。
技术：Java 17 + Spring Boot 2.7.3 + MyBatis（注解 Mapper）+ Oracle，端口 8087，中文注释。
结构同 TMS：`controller/service/mapper/domain/config/integration`，Map 行仓储，
demo profile 内存仓储+种子、prod Oracle/MyBatis，服务层无感知可替换。

## 启动

```bash
# 构建（离线仓库须显式指定本地仓库路径，Java user.home 与 HOME 不一致时会找不到缓存）
export JAVA_HOME=~/workspace/integration-test/tools/jdk17
export PATH=$JAVA_HOME/bin:~/workspace/integration-test/tools/maven/bin:$PATH
mvn -o -Dmaven.repo.local=$HOME/.m2/repository test
mvn -o -Dmaven.repo.local=$HOME/.m2/repository package -DskipTests

# demo 冒烟（无 Oracle/Kafka，内存种子，重启重置）
java -jar target/sky-wms-1.0-SNAPSHOT.jar --spring.profiles.active=demo

# prod（Oracle + 环境变量密钥）
WMS_DB_URL=jdbc:oracle:thin:@localhost:1521/FREEPDB1 WMS_DB_USERNAME=sky_wms \
WMS_DB_PASSWORD=... WMS_JWT_SECRET=<长随机串> \
java -jar target/sky-wms-1.0-SNAPSHOT.jar
# 建表：src/main/resources/db/schema-oracle.sql
```

演示账号（仅 demo 种子，**上线必改**，prod 不种演示账号，首个管理员走
`WMS_ADMIN_USERNAME/WMS_ADMIN_PASSWORD` 初始化）：

| 账号 | 口令 | 角色 |
|---|---|---|
| admin | Wms@123456 | warehouse-admin 全操作 |
| operator | Wms@123456 | operator 作业确认 |
| viewer | Wms@123456 | viewer 只读 |

## 认证与权限（后端强制）

- 本地 JWT（HS256，`WMS_JWT_SECRET` 缺省拒绝启动，demo 除外）+ OIDC 开关默认关
  （`WMS_OIDC_ENABLED`，手写 RS256/JWKS 校验同 TMS；开启后与本地并行，
  有效角色=本地与令牌取低，未建档拒绝）。
- 权限矩阵 `Permissions`：`wms:read` 三角色 / `wms:operate` admin+operator /
  `wms:admin` 仅 warehouse-admin（波次组波下发完成、盘点创建审批、入库建单、集成模拟重试）。
  无 token 401、无权限 403，信封 `{code,msg,data}`（1 成功 0 失败）。

## 功能落点

- W0 库位主数据：中央仓三温区（常温/冷藏/冷冻）204 库位，编码 `A01-03-2-1`
  （温区前缀-巷道-货架-层-位），容量/承重、状态 EMPTY/OCCUPIED/LOCKED/FROZEN、
  ABC 与周转分区（FAST/NORMAL/SLOW）、周转箱/托盘容器；`/api/locations/map` 热力占用。
- W1 入库：收货登记（ERP 采购/MES 完工/手工）、质检抽检预留（实收≥100 标记 SAMPLE）、
  批次保质期、上架策略推荐（温区硬匹配+同品集中+ABC 周转分区+就近+空位，锁定/冻结/容量过滤）、
  扫码上架确认、cross-dock 收货直转集货。
- W2 出库：波次按线路+时段组波（超 `WMS_WAVE_MAX_ORDERS` 拆波）、整箱/拆零
  （阈值 `WMS_WHOLE_CASE_THRESHOLD`）、FEFO 分配批次、S 型/最近邻路径优化取短、
  扫码拣货/缺货登记、波次完成做复核称重（weightKg）+打包贴标（箱标码）+集货交接 TMS。
- W3 移库/补货（生成任务扫码确认）、盘点（全盘/循环/盲盘隐藏账面，差异审批调账）、
  冻结/解冻、效期预警（`WMS_EXPIRY_WARN_DAYS`）、FEFO 强制（过期/冻结不可分配）。
- W4 绩效：拣货量/小时、波次完成率与平均时长、盘点差异率、库位占用/容量利用、平均履约时长。

## 联动

- 入站（Kafka 开关 `WMS_KAFKA_ENABLED` 默认关）：`inventory-events`
  PURCHASE_RECEIVED、`production-events` WORK_ORDER_COMPLETED→入库单；
  `requisition-events` REQUISITION_APPROVED→出库单+波次；
  `supplier-events` ASN_CREATED→PREORDER 预告单；无关事件 IGNORED。
  `POST /api/integration/simulate` 同处理链。详见设计说明文末联动补强。
  eventId 幂等（processed_event 去重，重复返回 DUPLICATE），失败进异常队列可重试。
- 出站 Outbox 落库 `wms-events`：PUTAWAY_COMPLETED / PICKING_COMPLETED /
  STOCKTAKE_DIFF / BATCH_FROZEN / COLLECTION_COMPLETED；Kafka 开时定时发送置 SENT，
  关时只落库可查 `/api/integration/outbox`。

## API 契约

与统一契约一致，无偏差。补充说明：

- `POST /api/inbound/orders/{id}/putaway` 生成上架任务（返回含 `tasks`），
  扫码确认走 `POST /api/tasks/{id}/confirm {scanCode,qty}`；
  scanCode 须为目标/源库位码或 SKU 码，不匹配报错。
- `POST /api/waves/{id}/release` 返回含拣货 `tasks`、`pathMethod`、`pathDistance`；
  `complete` 可传 `{weightKg}`，返回含箱标 `labels`。
- 入库/出库建单与集成指令 `lines` 明细必填；盘点 `count` 按 `locationCode` 定位行
  （同库位多 SKU 可加传 `skuCode`）。
- 列表接口返回数组（非分页），行字段 camelCase；状态/温区为英文枚举，
  库位行附 `zoneLabel`（常温/冷藏/冷冻）与 `occupancyRate`。

## 已知限制

- 列表全表返回、服务层过滤聚合（演示规模，同 TMS）；生产应加 WHERE/索引与分页。
- 质检为抽检标记预留，未做质检单流程；称重为传值记录，未接电子秤。
- prod Oracle/Kafka/OIDC 未做运行时联调（本机无 Oracle），Mapper/DDL 与 demo 同字段生成。
