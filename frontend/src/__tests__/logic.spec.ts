// 纯逻辑单测：热力、效期、拣货路径蛇形、上架推荐、盘点差异、扫码解析。
import { describe, expect, it } from 'vitest'
import {
  daysUntil, expiryLevel, heatColor, occupancy, parseScan, recommendPutaway,
  scanMatchesTask, sortPickingPath, stocktakeDiff, stocktakeSummary,
} from '../logic/wms'
import type { LocationItem, TaskItem } from '../types'

function loc(partial: Partial<LocationItem>): LocationItem {
  return {
    id: 1, code: 'A-01-01-1', zone: 'AMBIENT', zoneName: '常温区', aisle: 1, bay: 1, level: 1,
    status: 'OCCUPIED', capacity: 100, usedQty: 50, ...partial,
  }
}

function task(partial: Partial<TaskItem>): TaskItem {
  return {
    id: 1, taskNo: 'TK-1', type: 'PICKING', status: 'PENDING', locationCode: 'A-01-01-1',
    zone: 'AMBIENT', aisle: 1, bay: 1, level: 1, skuCode: 'SKU-1001', skuName: '米',
    qty: 5, doneQty: 0, priority: 1, ...partial,
  }
}

describe('occupancy / heatColor', () => {
  it('占用率按 used/capacity 计算并封顶100', () => {
    expect(occupancy(loc({ usedQty: 30 }))).toBe(30)
    expect(occupancy(loc({ usedQty: 150 }))).toBe(100)
    expect(occupancy(loc({ capacity: 0, usedQty: 0 }))).toBe(0)
  })
  it('热力色随占用升高，冻结优先灰蓝', () => {
    expect(heatColor(loc({ usedQty: 0, status: 'EMPTY' }))).toBe('#dcfce7')
    expect(heatColor(loc({ usedQty: 95 }))).toBe('#f87171')
    expect(heatColor(loc({ usedQty: 95, status: 'FROZEN', frozen: true }))).toBe('#64748b')
  })
})

describe('expiry', () => {
  it('daysUntil 按自然日计算', () => {
    const today = new Date(2026, 11, 27)
    expect(daysUntil('2026-12-27', today)).toBe(0)
    expect(daysUntil('2027-01-03', today)).toBe(7)
    expect(daysUntil('2026-12-20', today)).toBe(-7)
  })
  it('效期分级边界', () => {
    expect(expiryLevel(-1)).toBe('EXPIRED')
    expect(expiryLevel(7)).toBe('CRITICAL')
    expect(expiryLevel(8)).toBe('WARNING')
    expect(expiryLevel(31)).toBe('NOTICE')
  })
})

describe('sortPickingPath 拣货路径', () => {
  it('温区常温→冷蔵→冷凍，偶数通道 bay 降序蛇形', () => {
    const sorted = sortPickingPath([
      task({ id: 1, zone: 'FROZEN', aisle: 1, bay: 1 }),
      task({ id: 2, zone: 'AMBIENT', aisle: 2, bay: 3 }),
      task({ id: 3, zone: 'AMBIENT', aisle: 2, bay: 7 }),
      task({ id: 4, zone: 'CHILLED', aisle: 1, bay: 1 }),
      task({ id: 5, zone: 'AMBIENT', aisle: 1, bay: 2 }),
    ])
    expect(sorted.map((t) => t.id)).toEqual([5, 3, 2, 4, 1])
    expect(sorted.map((t) => t.seq)).toEqual([1, 2, 3, 4, 5])
  })
})

describe('recommendPutaway 上架推荐', () => {
  it('优先同SKU合并，其次占用适中，最后空位；冻结与容量不足排除', () => {
    const locations = [
      loc({ id: 1, code: 'A-01-01-1', skuCode: 'SKU-1001', usedQty: 60 }),
      loc({ id: 2, code: 'A-01-02-1', skuCode: 'SKU-1002', usedQty: 70 }),
      loc({ id: 3, code: 'A-01-03-1', status: 'EMPTY', usedQty: 0 }),
      loc({ id: 4, code: 'A-01-04-1', skuCode: 'SKU-1001', usedQty: 10, status: 'FROZEN', frozen: true }),
      loc({ id: 5, code: 'C-01-01-1', zone: 'CHILLED', skuCode: 'SKU-1001', usedQty: 10 }),
    ]
    const rec = recommendPutaway(locations, 'SKU-1001', 'AMBIENT', 30)
    expect(rec?.location.code).toBe('A-01-01-1')
    expect(rec?.reason).toContain('同SKU')
    // 数量超过同SKU剩余容量时退到空位（占用适中者容量也不够）
    const rec2 = recommendPutaway(locations, 'SKU-1001', 'AMBIENT', 90)
    expect(rec2?.location.code).toBe('A-01-03-1')
    expect(recommendPutaway(locations, 'SKU-1001', 'FROZEN', 10)).toBeNull()
  })
})

describe('stocktake 盘点差异', () => {
  it('未录入为 null，盘盈盘亏正负正确', () => {
    const line = { id: 1, locationCode: 'A-01-01-1', skuCode: 'SKU-1', skuName: 'x', bookQty: 50 }
    expect(stocktakeDiff({ ...line, countedQty: null })).toBeNull()
    expect(stocktakeDiff({ ...line, countedQty: 55 })).toBe(5)
    expect(stocktakeDiff({ ...line, countedQty: 48 })).toBe(-2)
    const summary = stocktakeSummary([
      { ...line, countedQty: 55 },
      { ...line, id: 2, countedQty: 50 },
      { ...line, id: 3, countedQty: null },
    ])
    expect(summary).toEqual({ total: 3, counted: 2, diffLines: 1, diffQty: 5 })
  })
})

describe('parseScan / scanMatchesTask 扫码', () => {
  it('解析棚番、SKU 与带前缀二维码', () => {
    expect(parseScan('A-03-12-2')).toEqual({ kind: 'location', value: 'A-03-12-2', batchNo: undefined })
    expect(parseScan('sku-1001').kind).toBe('sku')
    expect(parseScan('LOC:C-01-02-1|BATCH:B20261225')).toEqual(
      { kind: 'location', value: 'C-01-02-1', batchNo: 'B20261225' })
    expect(parseScan('随便什么').kind).toBe('unknown')
  })
  it('扫码与任务匹配校验', () => {
    const t = task({ locationCode: 'A-03-12-2', skuCode: 'SKU-1001' })
    expect(scanMatchesTask('A-03-12-2', t)).toBe(true)
    expect(scanMatchesTask('SKU:SKU-1001', t)).toBe(true)
    expect(scanMatchesTask('A-03-12-3', t)).toBe(false)
    expect(scanMatchesTask('SKU-9999', t)).toBe(false)
  })
})
