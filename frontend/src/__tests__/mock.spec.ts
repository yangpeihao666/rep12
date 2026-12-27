// mock 演示数据单测：登录、入库收货上架推进、波次生成发布、任务确认/缺货、
// 盘点审核调整库存、冻结/移库校验、效期预警与看板一致性。
import { beforeEach, describe, expect, it } from 'vitest'
import { mockApi, resetMock } from '../api/mock'

beforeEach(() => resetMock())

describe('mock 登录', () => {
  it('演示账号角色映射，口令错误抛错', () => {
    expect(mockApi.login('admin', 'Wms@123456').role).toBe('admin')
    expect(mockApi.login('operator', 'Wms@123456').role).toBe('operator')
    expect(mockApi.login('viewer', 'Wms@123456').role).toBe('viewer')
    expect(() => mockApi.login('admin', 'wrong')).toThrow()
  })
})

describe('mock 入库流程', () => {
  it('收货生成上架推荐，上架后单据完成且库存增加', () => {
    const before = mockApi.dashboard().stockQty
    const received = mockApi.receiveInbound(1, { lines: [{ lineId: 11, qty: 58 }, { lineId: 12, qty: 80 }] })
    expect(received.status).toBe('RECEIVED')
    expect(received.lines[0].receivedQty).toBe(58)
    expect(received.lines[0].recommendedLocationCode).toBeTruthy()
    const done = mockApi.putawayInbound(1)
    expect(done.status).toBe('DONE')
    expect(done.lines.every((l) => l.putawayQty === l.receivedQty)).toBe(true)
    expect(mockApi.dashboard().stockQty).toBe(before + 138)
  })
  it('新建入库单出现在列表首位', () => {
    const order = mockApi.createInbound({ supplierName: '测试供应商', skuCode: 'SKU-3001', qty: 25 })
    expect(mockApi.inboundOrders()[0].id).toBe(order.id)
    expect(order.lines[0].zone).toBe('FROZEN')
  })
})

describe('mock 波次与任务', () => {
  it('生成波次带拣货任务，发布后可确认推进，缺货登记改状态', () => {
    const wave = mockApi.generateWave({ strategy: '按温区分波' })
    expect(wave.status).toBe('DRAFT')
    expect(wave.taskCount).toBeGreaterThan(0)
    const waveTasks = mockApi.tasks().filter((t) => t.waveNo === wave.waveNo)
    expect(waveTasks.length).toBe(wave.taskCount)
    expect(mockApi.releaseWave(wave.id).status).toBe('RELEASED')
    const confirmed = mockApi.confirmTask(waveTasks[0].id, { qty: waveTasks[0].qty })
    expect(confirmed.status).toBe('DONE')
    const shortage = mockApi.shortageTask(waveTasks[1].id, { reason: '库位无货', actualQty: 0 })
    expect(shortage.status).toBe('SHORTAGE')
    expect(mockApi.completeWave(wave.id).status).toBe('DONE')
  })
})

describe('mock 盘点与库存操作', () => {
  it('盘点录入后待审核，审核按实盘调整库位库存', () => {
    const st = mockApi.createStocktake({ zone: 'AMBIENT' })
    expect(st.lines.length).toBeGreaterThan(0)
    const lines = st.lines.map((l, i) => ({ lineId: l.id, countedQty: i === 0 ? l.bookQty - 3 : l.bookQty }))
    const counted = mockApi.countStocktake(st.id, { lines })
    expect(counted.status).toBe('REVIEW')
    expect(counted.lines[0].diffQty).toBe(-3)
    const approved = mockApi.approveStocktake(st.id)
    expect(approved.status).toBe('APPROVED')
    const loc = mockApi.locations().find((l) => l.code === st.lines[0].locationCode)!
    expect(loc.usedQty).toBe(st.lines[0].bookQty - 3)
  })
  it('冻结后不可移库/补货，解冻恢复；移库数量校验', () => {
    const occupied = mockApi.locations().find((l) => l.skuCode && !l.frozen && l.usedQty >= 10)!
    const empty = mockApi.locations().find((l) => l.status === 'EMPTY' && l.zone === occupied.zone)!
    mockApi.freezeInventory({ locationCode: occupied.code })
    expect(() => mockApi.moveInventory({ fromLocationCode: occupied.code, toLocationCode: empty.code, qty: 1 })).toThrow()
    expect(() => mockApi.replenishInventory({ locationCode: occupied.code, qty: 1 })).toThrow()
    mockApi.unfreezeInventory({ locationCode: occupied.code })
    expect(() => mockApi.moveInventory(
      { fromLocationCode: occupied.code, toLocationCode: empty.code, qty: occupied.usedQty + 1 })).toThrow()
    const moved = mockApi.moveInventory({ fromLocationCode: occupied.code, toLocationCode: empty.code, qty: 5 })
    expect(moved.to.usedQty).toBe(5)
    expect(moved.to.skuCode).toBe(occupied.skuCode)
  })
})

describe('mock 看板/地图/预警/绩效', () => {
  it('三温区地图齐全，看板利用率与库位一致', () => {
    const map = mockApi.locationMap()
    expect(map.zones.map((z) => z.zone)).toEqual(['AMBIENT', 'CHILLED', 'FROZEN'])
    const dash = mockApi.dashboard()
    expect(dash.totalLocations).toBe(map.zones.reduce((s, z) => s + z.locations.length, 0))
    expect(dash.zones).toHaveLength(3)
  })
  it('效期预警只含30天内且按剩余天数升序', () => {
    const alerts = mockApi.expiryAlerts()
    expect(alerts.every((a) => a.daysLeft <= 30)).toBe(true)
    const days = alerts.map((a) => a.daysLeft)
    expect(days).toEqual([...days].sort((a, b) => a - b))
  })
  it('绩效汇总等于明细之和', () => {
    const perf = mockApi.performance()
    expect(perf.totalPickQty).toBe(perf.rows.reduce((s, r) => s + r.pickQty, 0))
  })
})
