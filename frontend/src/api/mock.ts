// 演示数据（mock）：后端 8087 不可用时降级使用，页面明确标注「演示数据」。
// mock 为有状态内存库：收货/上架/波次/任务确认/盘点/冻结等操作会真实推进状态，
// 刷新页面后重置。数据为餐饮集团中央仓场景（常温/冷蔵/冷凍三温区）。
import { daysUntil, expiryLevel, recommendPutaway, sortPickingPath } from '../logic/wms'
import type {
  Dashboard, ExpiryAlert, InboundOrder, LocationItem, LocationMap, LoginResult,
  Performance, Role, Stocktake, TaskItem, TempZone, Wave,
} from '../types'

const ZONE_PREFIX: Record<TempZone, string> = { AMBIENT: 'A', CHILLED: 'C', FROZEN: 'F' }
const ZONE_NAME: Record<TempZone, string> = { AMBIENT: '常温区', CHILLED: '冷藏区（冷蔵）', FROZEN: '冷冻区（冷凍）' }

const SKUS: Array<{ code: string; name: string; zone: TempZone }> = [
  { code: 'SKU-1001', name: '越光米 10kg', zone: 'AMBIENT' },
  { code: 'SKU-1002', name: '薄力小麦粉 25kg', zone: 'AMBIENT' },
  { code: 'SKU-1003', name: '浓口酱油 18L', zone: 'AMBIENT' },
  { code: 'SKU-1004', name: '味噌 10kg', zone: 'AMBIENT' },
  { code: 'SKU-2001', name: '牛乳 1L×12', zone: 'CHILLED' },
  { code: 'SKU-2002', name: '鸡蛋 L 10个×20', zone: 'CHILLED' },
  { code: 'SKU-2003', name: '鸡腿肉 2kg', zone: 'CHILLED' },
  { code: 'SKU-2004', name: '生菜 12玉', zone: 'CHILLED' },
  { code: 'SKU-3001', name: '冷冻薯条 2kg', zone: 'FROZEN' },
  { code: 'SKU-3002', name: '冷冻饺子 50个', zone: 'FROZEN' },
  { code: 'SKU-3003', name: '冷冻三文鱼排 1kg', zone: 'FROZEN' },
  { code: 'SKU-3004', name: '冰淇淋 香草 2L', zone: 'FROZEN' },
]

// 确定性伪随机，保证每次演示数据一致、可复现。
function seeded(seed: number) {
  let s = seed
  return () => {
    s = (s * 1103515245 + 12345) % 2147483648
    return s / 2147483648
  }
}

function datePlus(days: number): string {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return d.toISOString().slice(0, 10)
}

function buildLocations(): LocationItem[] {
  const rand = seeded(20261227)
  const list: LocationItem[] = []
  let id = 1
  ;(['AMBIENT', 'CHILLED', 'FROZEN'] as TempZone[]).forEach((zone) => {
    const skus = SKUS.filter((s) => s.zone === zone)
    for (let aisle = 1; aisle <= 4; aisle++) {
      for (let bay = 1; bay <= 8; bay++) {
        for (let level = 1; level <= 3; level++) {
          const code = `${ZONE_PREFIX[zone]}-${String(aisle).padStart(2, '0')}-${String(bay).padStart(2, '0')}-${level}`
          const r = rand()
          const capacity = 100
          if (r < 0.18) {
            list.push({ id: id++, code, zone, zoneName: ZONE_NAME[zone], aisle, bay, level, status: 'EMPTY', capacity, usedQty: 0 })
          } else {
            const sku = skus[Math.floor(rand() * skus.length)]
            const usedQty = 15 + Math.floor(rand() * 85)
            const frozen = rand() < 0.03
            list.push({
              id: id++, code, zone, zoneName: ZONE_NAME[zone], aisle, bay, level,
              status: frozen ? 'FROZEN' : usedQty >= 95 ? 'FULL' : 'OCCUPIED',
              capacity, usedQty, skuCode: sku.code, skuName: sku.name,
              batchNo: `B${datePlus(-Math.floor(rand() * 20)).replace(/-/g, '')}`,
              expiryDate: datePlus(3 + Math.floor(rand() * 120)),
              frozen,
            })
          }
        }
      }
    }
  })
  return list
}

interface MockState {
  locations: LocationItem[]
  inbound: InboundOrder[]
  waves: Wave[]
  tasks: TaskItem[]
  stocktakes: Stocktake[]
  seq: number
}

function buildState(): MockState {
  const locations = buildLocations()
  const inbound: InboundOrder[] = [
    {
      id: 1, orderNo: 'IN-20261227-001', supplierName: '全农食品配送', status: 'PENDING',
      eta: datePlus(0) + ' 09:00', createdAt: datePlus(-1) + ' 15:20',
      lines: [
        { id: 11, skuCode: 'SKU-1001', skuName: '越光米 10kg', zone: 'AMBIENT', planQty: 60, receivedQty: 0, putawayQty: 0, batchNo: 'B20261220', expiryDate: datePlus(150) },
        { id: 12, skuCode: 'SKU-2003', skuName: '鸡腿肉 2kg', zone: 'CHILLED', planQty: 80, receivedQty: 0, putawayQty: 0, batchNo: 'B20261226', expiryDate: datePlus(6) },
      ],
    },
    {
      id: 2, orderNo: 'IN-20261227-002', supplierName: '雪印冷链物流', status: 'RECEIVED',
      eta: datePlus(0) + ' 07:30', createdAt: datePlus(-1) + ' 11:05',
      lines: [
        { id: 21, skuCode: 'SKU-3001', skuName: '冷冻薯条 2kg', zone: 'FROZEN', planQty: 50, receivedQty: 50, putawayQty: 0, batchNo: 'B20261210', expiryDate: datePlus(200) },
        { id: 22, skuCode: 'SKU-2001', skuName: '牛乳 1L×12', zone: 'CHILLED', planQty: 40, receivedQty: 38, putawayQty: 0, batchNo: 'B20261225', expiryDate: datePlus(9) },
      ],
    },
    {
      id: 3, orderNo: 'IN-20261226-003', supplierName: '味之素业务用', status: 'DONE',
      eta: datePlus(-1) + ' 10:00', createdAt: datePlus(-2) + ' 09:40',
      lines: [
        { id: 31, skuCode: 'SKU-3002', skuName: '冷冻饺子 50个', zone: 'FROZEN', planQty: 30, receivedQty: 30, putawayQty: 30, batchNo: 'B20261201', expiryDate: datePlus(240) },
      ],
    },
  ]
  // 为已收货未上架行预填上架推荐（与后端推荐口径一致）
  for (const o of inbound) {
    for (const l of o.lines) {
      const remain = l.receivedQty - l.putawayQty
      if (remain > 0) {
        const rec = recommendPutaway(locations, l.skuCode, l.zone, remain)
        if (rec) { l.recommendedLocationCode = rec.location.code; l.recommendReason = rec.reason }
      }
    }
  }

  const waves: Wave[] = [
    { id: 1, waveNo: 'WV-20261227-01', status: 'PICKING', strategy: '按门店路线合并', orderCount: 18, taskCount: 8, doneTaskCount: 2, createdAt: datePlus(0) + ' 06:10', releasedAt: datePlus(0) + ' 06:30' },
    { id: 2, waveNo: 'WV-20261227-02', status: 'DRAFT', strategy: '按温区分波', orderCount: 12, taskCount: 0, doneTaskCount: 0, createdAt: datePlus(0) + ' 08:45' },
  ]

  const occupied = locations.filter((l) => l.skuCode && !l.frozen)
  const pick = (i: number) => occupied[(i * 37) % occupied.length]
  const rawTasks: TaskItem[] = Array.from({ length: 8 }, (_, i) => {
    const loc = pick(i + 1)
    return {
      id: i + 1, taskNo: `TK-P${String(i + 1).padStart(3, '0')}`, type: 'PICKING' as const,
      status: i < 2 ? 'DONE' as const : 'PENDING' as const, waveNo: 'WV-20261227-01',
      locationCode: loc.code, zone: loc.zone, aisle: loc.aisle, bay: loc.bay, level: loc.level,
      skuCode: loc.skuCode!, skuName: loc.skuName!, qty: 4 + i * 2, doneQty: i < 2 ? 4 + i * 2 : 0,
      batchNo: loc.batchNo, expiryDate: loc.expiryDate, assignee: 'operator', priority: 1,
    }
  })
  const putLoc = locations.find((l) => l.zone === 'FROZEN' && l.skuCode === 'SKU-3001') || occupied[0]
  rawTasks.push({
    id: 9, taskNo: 'TK-U001', type: 'PUTAWAY', status: 'PENDING', locationCode: putLoc.code,
    zone: putLoc.zone, aisle: putLoc.aisle, bay: putLoc.bay, level: putLoc.level,
    skuCode: 'SKU-3001', skuName: '冷冻薯条 2kg', qty: 50, doneQty: 0, batchNo: 'B20261210',
    expiryDate: datePlus(200), assignee: 'operator', priority: 2,
  })
  const repLoc = pick(20)
  rawTasks.push({
    id: 10, taskNo: 'TK-R001', type: 'REPLENISH', status: 'PENDING', locationCode: repLoc.code,
    zone: repLoc.zone, aisle: repLoc.aisle, bay: repLoc.bay, level: repLoc.level,
    skuCode: repLoc.skuCode!, skuName: repLoc.skuName!, qty: 20, doneQty: 0,
    batchNo: repLoc.batchNo, expiryDate: repLoc.expiryDate, assignee: 'operator', priority: 3,
  })
  const tasks = sortPickingPath(rawTasks.filter((t) => t.type === 'PICKING'))
    .concat(rawTasks.filter((t) => t.type !== 'PICKING'))

  const stocktakes: Stocktake[] = [
    {
      id: 1, stocktakeNo: 'ST-20261227-01', status: 'COUNTING', scope: '冷蔵区 C-01 通道',
      createdAt: datePlus(0) + ' 07:00',
      lines: locations.filter((l) => l.zone === 'CHILLED' && l.aisle === 1 && l.skuCode).slice(0, 6)
        .map((l, i) => ({
          id: 100 + i, locationCode: l.code, skuCode: l.skuCode!, skuName: l.skuName!,
          bookQty: l.usedQty, countedQty: i < 2 ? l.usedQty : null,
        })),
    },
  ]

  return { locations, inbound, waves, tasks, stocktakes, seq: 1000 }
}

let state = buildState()
export function resetMock() { state = buildState() }

const clone = <T>(v: T): T => JSON.parse(JSON.stringify(v)) as T

export const mockApi = {
  login(username: string, password: string): LoginResult {
    if (password !== 'Wms@123456') throw new Error('口令错误（演示口令 Wms@123456）')
    const role: Role = username === 'admin' ? 'admin' : username === 'viewer' ? 'viewer' : 'operator'
    const displayName = role === 'admin' ? '仓储主管' : role === 'viewer' ? '只读查看' : '作业员・田中'
    return { token: `demo-token-${username}`, username, displayName, role }
  },

  dashboard(): Dashboard {
    const locs = state.locations
    const used = locs.filter((l) => l.usedQty > 0)
    const zones = (['AMBIENT', 'CHILLED', 'FROZEN'] as TempZone[]).map((zone) => {
      const zs = locs.filter((l) => l.zone === zone)
      const zu = zs.filter((l) => l.usedQty > 0).length
      return {
        zone, zoneName: ZONE_NAME[zone], totalLocations: zs.length, usedLocations: zu,
        utilization: Math.round((zu / zs.length) * 100),
      }
    })
    return {
      totalLocations: locs.length, usedLocations: used.length,
      utilization: Math.round((used.length / locs.length) * 100),
      skuCount: new Set(used.map((l) => l.skuCode)).size,
      stockQty: used.reduce((s, l) => s + l.usedQty, 0),
      pendingInbound: state.inbound.filter((o) => o.status !== 'DONE' && o.status !== 'CANCELLED').length,
      pendingTasks: state.tasks.filter((t) => t.status === 'PENDING' || t.status === 'DOING').length,
      activeWaves: state.waves.filter((w) => w.status === 'RELEASED' || w.status === 'PICKING').length,
      expiryAlerts: this.expiryAlerts().length,
      zones, todayInboundQty: 118, todayOutboundQty: 342,
    }
  },

  locations(params?: { zone?: string; status?: string; keyword?: string }): LocationItem[] {
    let list = state.locations
    if (params?.zone) list = list.filter((l) => l.zone === params.zone)
    if (params?.status) list = list.filter((l) => l.status === params.status)
    if (params?.keyword) {
      const k = params.keyword.toUpperCase()
      list = list.filter((l) => l.code.includes(k) || (l.skuCode || '').includes(k) || (l.skuName || '').includes(params.keyword!))
    }
    return clone(list)
  },

  locationMap(): LocationMap {
    return {
      zones: (['AMBIENT', 'CHILLED', 'FROZEN'] as TempZone[]).map((zone) => ({
        zone, zoneName: ZONE_NAME[zone],
        locations: clone(state.locations.filter((l) => l.zone === zone)),
      })),
    }
  },

  inboundOrders(): InboundOrder[] { return clone(state.inbound) },

  createInbound(body: { supplierName: string; skuCode: string; qty: number }): InboundOrder {
    const sku = SKUS.find((s) => s.code === body.skuCode) || SKUS[0]
    const order: InboundOrder = {
      id: ++state.seq, orderNo: `IN-${datePlus(0).replace(/-/g, '')}-${String(state.seq).slice(-3)}`,
      supplierName: body.supplierName || '未指定供应商', status: 'PENDING',
      eta: datePlus(1) + ' 09:00', createdAt: datePlus(0) + ' ' + new Date().toTimeString().slice(0, 5),
      lines: [{
        id: ++state.seq, skuCode: sku.code, skuName: sku.name, zone: sku.zone,
        planQty: body.qty, receivedQty: 0, putawayQty: 0,
        batchNo: `B${datePlus(0).replace(/-/g, '')}`, expiryDate: datePlus(90),
      }],
    }
    state.inbound.unshift(order)
    return clone(order)
  },

  receiveInbound(id: number, body?: { lines?: Array<{ lineId: number; qty: number }> }): InboundOrder {
    const order = state.inbound.find((o) => o.id === id)
    if (!order) throw new Error('入库单不存在')
    for (const line of order.lines) {
      const input = body?.lines?.find((l) => l.lineId === line.id)
      line.receivedQty = input ? input.qty : line.planQty
      const rec = recommendPutaway(state.locations, line.skuCode, line.zone, line.receivedQty - line.putawayQty)
      if (rec) { line.recommendedLocationCode = rec.location.code; line.recommendReason = rec.reason }
    }
    order.status = 'RECEIVED'
    return clone(order)
  },

  putawayInbound(id: number): InboundOrder {
    const order = state.inbound.find((o) => o.id === id)
    if (!order) throw new Error('入库单不存在')
    for (const line of order.lines) {
      const qty = line.receivedQty - line.putawayQty
      if (qty <= 0) continue
      const rec = recommendPutaway(state.locations, line.skuCode, line.zone, qty)
      if (rec) {
        const loc = state.locations.find((l) => l.id === rec.location.id)!
        loc.usedQty += qty
        loc.skuCode = line.skuCode; loc.skuName = line.skuName
        loc.batchNo = line.batchNo; loc.expiryDate = line.expiryDate
        loc.status = loc.usedQty >= loc.capacity * 0.95 ? 'FULL' : 'OCCUPIED'
        line.recommendedLocationCode = loc.code; line.recommendReason = rec.reason
      }
      line.putawayQty = line.receivedQty
    }
    order.status = 'DONE'
    return clone(order)
  },

  tasks(): TaskItem[] { return clone(state.tasks) },

  confirmTask(id: number, body?: { qty?: number; scanCode?: string }): TaskItem {
    const task = state.tasks.find((t) => t.id === id)
    if (!task) throw new Error('任务不存在')
    task.doneQty = body?.qty ?? task.qty
    task.status = 'DONE'
    const wave = state.waves.find((w) => w.waveNo === task.waveNo)
    if (wave) {
      wave.doneTaskCount = state.tasks.filter((t) => t.waveNo === wave.waveNo && t.status === 'DONE').length
      if (wave.doneTaskCount >= wave.taskCount && wave.taskCount > 0) wave.status = 'DONE'
    }
    return clone(task)
  },

  shortageTask(id: number, body?: { reason?: string; actualQty?: number }): TaskItem {
    const task = state.tasks.find((t) => t.id === id)
    if (!task) throw new Error('任务不存在')
    task.doneQty = body?.actualQty ?? 0
    task.status = 'SHORTAGE'
    return clone(task)
  },

  waves(): Wave[] { return clone(state.waves) },

  generateWave(body?: { strategy?: string }): Wave {
    const occupied = state.locations.filter((l) => l.skuCode && !l.frozen && l.usedQty > 10)
    const waveNo = `WV-${datePlus(0).replace(/-/g, '')}-${String(state.waves.length + 1).padStart(2, '0')}`
    const newTasks: TaskItem[] = Array.from({ length: 6 }, (_, i) => {
      const loc = occupied[(i * 53 + state.seq) % occupied.length]
      return {
        id: ++state.seq, taskNo: `TK-P${String(state.seq).slice(-3)}`, type: 'PICKING' as const,
        status: 'PENDING' as const, waveNo, locationCode: loc.code, zone: loc.zone,
        aisle: loc.aisle, bay: loc.bay, level: loc.level, skuCode: loc.skuCode!, skuName: loc.skuName!,
        qty: 3 + i * 3, doneQty: 0, batchNo: loc.batchNo, expiryDate: loc.expiryDate,
        assignee: 'operator', priority: 1,
      }
    })
    state.tasks.push(...sortPickingPath(newTasks))
    const wave: Wave = {
      id: ++state.seq, waveNo, status: 'DRAFT', strategy: body?.strategy || '按门店路线合并',
      orderCount: 10 + (state.seq % 9), taskCount: newTasks.length, doneTaskCount: 0,
      createdAt: datePlus(0) + ' ' + new Date().toTimeString().slice(0, 5),
    }
    state.waves.unshift(wave)
    return clone(wave)
  },

  releaseWave(id: number): Wave {
    const wave = state.waves.find((w) => w.id === id)
    if (!wave) throw new Error('波次不存在')
    wave.status = 'RELEASED'
    wave.releasedAt = datePlus(0) + ' ' + new Date().toTimeString().slice(0, 5)
    return clone(wave)
  },

  completeWave(id: number): Wave {
    const wave = state.waves.find((w) => w.id === id)
    if (!wave) throw new Error('波次不存在')
    wave.status = 'DONE'
    wave.doneTaskCount = wave.taskCount
    state.tasks.filter((t) => t.waveNo === wave.waveNo && t.status === 'PENDING')
      .forEach((t) => { t.status = 'DONE'; t.doneQty = t.qty })
    return clone(wave)
  },

  stocktakes(): Stocktake[] { return clone(state.stocktakes) },

  createStocktake(body?: { scope?: string; zone?: TempZone }): Stocktake {
    const zone = body?.zone || 'AMBIENT'
    const lines = state.locations.filter((l) => l.zone === zone && l.skuCode).slice(0, 8)
      .map((l) => ({
        id: ++state.seq, locationCode: l.code, skuCode: l.skuCode!, skuName: l.skuName!,
        bookQty: l.usedQty, countedQty: null,
      }))
    const st: Stocktake = {
      id: ++state.seq, stocktakeNo: `ST-${datePlus(0).replace(/-/g, '')}-${String(state.stocktakes.length + 1).padStart(2, '0')}`,
      status: 'COUNTING', scope: body?.scope || ZONE_NAME[zone],
      createdAt: datePlus(0) + ' ' + new Date().toTimeString().slice(0, 5), lines,
    }
    state.stocktakes.unshift(st)
    return clone(st)
  },

  countStocktake(id: number, body: { lines: Array<{ lineId: number; countedQty: number }> }): Stocktake {
    const st = state.stocktakes.find((s) => s.id === id)
    if (!st) throw new Error('盘点单不存在')
    for (const input of body.lines) {
      const line = st.lines.find((l) => l.id === input.lineId)
      if (line) { line.countedQty = input.countedQty; line.diffQty = input.countedQty - line.bookQty }
    }
    if (st.lines.every((l) => l.countedQty !== null && l.countedQty !== undefined)) st.status = 'REVIEW'
    return clone(st)
  },

  approveStocktake(id: number): Stocktake {
    const st = state.stocktakes.find((s) => s.id === id)
    if (!st) throw new Error('盘点单不存在')
    // 审核后按实盘调整库位库存（盘盈盘亏入账）
    for (const line of st.lines) {
      if (line.countedQty === null || line.countedQty === undefined) continue
      const loc = state.locations.find((l) => l.code === line.locationCode)
      if (loc) {
        loc.usedQty = line.countedQty
        loc.status = loc.usedQty === 0 ? 'EMPTY' : loc.usedQty >= loc.capacity * 0.95 ? 'FULL' : 'OCCUPIED'
        if (loc.usedQty === 0) { loc.skuCode = undefined; loc.skuName = undefined }
      }
    }
    st.status = 'APPROVED'
    return clone(st)
  },

  moveInventory(body: { fromLocationCode: string; toLocationCode: string; qty: number }) {
    const from = state.locations.find((l) => l.code === body.fromLocationCode.toUpperCase())
    const to = state.locations.find((l) => l.code === body.toLocationCode.toUpperCase())
    if (!from || !to) throw new Error('源/目标棚番不存在')
    if (from.frozen || to.frozen) throw new Error('冻结库位不可移库')
    if (body.qty > from.usedQty) throw new Error('移库数量超过源库位库存')
    if (to.capacity - to.usedQty < body.qty) throw new Error('目标库位容量不足')
    to.skuCode = from.skuCode; to.skuName = from.skuName; to.batchNo = from.batchNo; to.expiryDate = from.expiryDate
    to.usedQty += body.qty; from.usedQty -= body.qty
    to.status = to.usedQty >= to.capacity * 0.95 ? 'FULL' : 'OCCUPIED'
    if (from.usedQty === 0) { from.status = 'EMPTY'; from.skuCode = undefined; from.skuName = undefined }
    return { from: clone(from), to: clone(to) }
  },

  replenishInventory(body: { locationCode: string; qty: number }) {
    const loc = state.locations.find((l) => l.code === body.locationCode.toUpperCase())
    if (!loc) throw new Error('棚番不存在')
    if (loc.frozen) throw new Error('冻结库位不可补货')
    loc.usedQty = Math.min(loc.capacity, loc.usedQty + body.qty)
    loc.status = loc.usedQty >= loc.capacity * 0.95 ? 'FULL' : 'OCCUPIED'
    return clone(loc)
  },

  freezeInventory(body: { locationCode: string }) {
    const loc = state.locations.find((l) => l.code === body.locationCode.toUpperCase())
    if (!loc) throw new Error('棚番不存在')
    loc.frozen = true; loc.status = 'FROZEN'
    return clone(loc)
  },

  unfreezeInventory(body: { locationCode: string }) {
    const loc = state.locations.find((l) => l.code === body.locationCode.toUpperCase())
    if (!loc) throw new Error('棚番不存在')
    loc.frozen = false
    loc.status = loc.usedQty === 0 ? 'EMPTY' : loc.usedQty >= loc.capacity * 0.95 ? 'FULL' : 'OCCUPIED'
    return clone(loc)
  },

  expiryAlerts(): ExpiryAlert[] {
    return state.locations
      .filter((l) => l.skuCode && l.expiryDate)
      .map((l) => {
        const daysLeft = daysUntil(l.expiryDate!)
        return {
          id: l.id, skuCode: l.skuCode!, skuName: l.skuName!, locationCode: l.code,
          batchNo: l.batchNo || '-', expiryDate: l.expiryDate!, daysLeft, qty: l.usedQty,
          level: expiryLevel(daysLeft),
        }
      })
      .filter((a) => a.daysLeft <= 30)
      .sort((a, b) => a.daysLeft - b.daysLeft)
  },

  performance(): Performance {
    const rows = [
      { operator: '田中健', pickTasks: 42, pickQty: 386, putawayQty: 120, countQty: 24, shortageCount: 1, accuracy: 99.2, avgMinutesPerTask: 3.4 },
      { operator: '佐藤美咲', pickTasks: 38, pickQty: 342, putawayQty: 96, countQty: 30, shortageCount: 0, accuracy: 100, avgMinutesPerTask: 3.1 },
      { operator: '铃木一郎', pickTasks: 35, pickQty: 298, putawayQty: 150, countQty: 12, shortageCount: 2, accuracy: 98.1, avgMinutesPerTask: 3.9 },
      { operator: '高桥翔', pickTasks: 29, pickQty: 251, putawayQty: 84, countQty: 18, shortageCount: 1, accuracy: 98.8, avgMinutesPerTask: 4.2 },
    ]
    return {
      date: datePlus(0),
      totalPickQty: rows.reduce((s, r) => s + r.pickQty, 0),
      totalPutawayQty: rows.reduce((s, r) => s + r.putawayQty, 0),
      accuracy: Math.round((rows.reduce((s, r) => s + r.accuracy, 0) / rows.length) * 10) / 10,
      rows,
    }
  },
}
