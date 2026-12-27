# 仓储管理 WMS 前端

Vue3 + Vite + TypeScript，手写 CSS（无 UI 框架），中文界面附日语术语（入庫／出庫／棚卸／ピッキング／棚番）。
同一 SPA 双形态：`/admin` 仓储管理端 + `/pda` 作业员 PDA/H5 大按钮扫码端。

## 运行

```bash
npm install
npm run dev        # http://localhost:5179 ，/api 代理到后端 http://localhost:8087
npm run typecheck  # vue-tsc
npm test           # Vitest 单测
npm run build      # 类型检查 + 生产构建
```

代理目标可用 `VITE_PROXY_TARGET` 覆盖。后端不可用时自动降级前端演示数据（mock，
有状态内存库，操作真实推进），页面顶部标注「演示数据（后端未连接）」。

## 演示账号

登录页一键填充，口令统一 `Wms@123456`：

| 账号 | 角色 | 落地页 |
|---|---|---|
| admin | 仓储主管 | /admin 管理端 |
| operator | 作业员 | /pda PDA 作业端 |
| viewer | 只读查看 | /admin（写操作按钮隐藏） |

## 页面与交互

- 管理端：总览看板（三温区占用/待办）、库位地图（SVG 自绘三温区热力、筛选、
  点击棚番详情、冻结/解冻/移库/补货）、入库管理（新建/收货录入差异/上架推荐棚番/
  确认上架）、波次拣货（生成/发布/完成、拣货路径顺序列表：常温→冷蔵→冷凍、
  通道蛇形）、作业任务（筛选/确认/缺货登记）、盘点（棚卸：录入实盘、差异实时、
  审核入账）、效期预警（分级筛选、FEFO 建议）、绩效（作业员实绩）。
- PDA 端：任务列表大卡片、扫码作业（摄像头 BarcodeDetector + getUserMedia，
  不支持时降级手输/扫码枪键盘楔入；扫棚番或 SKU 校验、数量步进、确认推进下一任务、
  缺货登记选原因+实有数）。

## API 契约

信封 `{code,msg,data}`，code 0/200 为成功；业务错误直接报错不降级，
仅网络错误/代理 502/503/504/非 JSON 响应（如 Vite 代理后端未启动时的 500 空响应）时降级 mock。端点（后端 8087）：

```
POST /api/auth/login
GET  /api/dashboard
GET  /api/locations            GET /api/locations/map
GET/POST /api/inbound/orders   POST /api/inbound/orders/{id}/receive|putaway
GET  /api/tasks                POST /api/tasks/{id}/confirm|shortage
GET  /api/waves                POST /api/waves/generate
POST /api/waves/{id}/release|complete
GET/POST /api/stocktakes       POST /api/stocktakes/{id}/count|approve
POST /api/inventory/move|replenish|freeze|unfreeze
GET  /api/alerts/expiry        GET /api/performance
```

请求体约定（前端发送）：login `{username,password}`；receive `{lines:[{lineId,qty}]}`；
confirm `{qty,scanCode}`；shortage `{reason,actualQty}`；generate `{strategy}`；
count `{lines:[{lineId,countedQty}]}`；move `{fromLocationCode,toLocationCode,qty}`；
replenish `{locationCode,qty}`；freeze/unfreeze `{locationCode}`；
createInbound `{supplierName,skuCode,qty}`；createStocktake `{scope?,zone?}`。
