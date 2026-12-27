// WMS 纯业务逻辑：热力色、效期等级、拣货路径、上架推荐、盘点差异、扫码解析。
// 全部为确定性纯函数，便于单测，也与后端规则口径保持一致。
import type { ExpiryAlert, LocationItem, StocktakeLine, TaskItem, TempZone } from '../types'

export const ZONE_LABEL: Record<TempZone, string> = {
  AMBIENT: '常温区（常温）',
  CHILLED: '冷藏区（冷蔵）',
  FROZEN: '冷冻区（冷凍）',
}

export const ZONE_SHORT: Record<TempZone, string> = {
  AMBIENT: '常温',
  CHILLED: '冷蔵',
  FROZEN: '冷凍',
}

/** 库位占用率 0-100，容量为 0 时按 0 处理。 */
export function occupancy(loc: Pick<LocationItem, 'capacity' | 'usedQty'>): number {
  if (!loc.capacity) return 0
  return Math.min(100, Math.round((loc.usedQty / loc.capacity) * 100))
}

/** 热力图颜色：空位浅灰绿 → 黄 → 橙 → 红；冻结/禁用用斜纹底色区分（返回灰蓝）。 */
export function heatColor(loc: LocationItem): string {
  if (loc.status === 'FROZEN' || loc.frozen) return '#64748b'
  if (loc.status === 'BLOCKED') return '#334155'
  const o = occupancy(loc)
  if (o === 0) return '#dcfce7'
  if (o < 40) return '#86efac'
  if (o < 70) return '#fde68a'
  if (o < 90) return '#fdba74'
  return '#f87171'
}

/** 距效期天数（按自然日，负数=已过期）。 */
export function daysUntil(dateStr: string, today = new Date()): number {
  const d = new Date(dateStr + 'T00:00:00')
  const t = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  return Math.round((d.getTime() - t.getTime()) / 86400000)
}

export function expiryLevel(daysLeft: number): ExpiryAlert['level'] {
  if (daysLeft < 0) return 'EXPIRED'
  if (daysLeft <= 7) return 'CRITICAL'
  if (daysLeft <= 30) return 'WARNING'
  return 'NOTICE'
}

export const EXPIRY_LABEL: Record<ExpiryAlert['level'], string> = {
  EXPIRED: '已过期',
  CRITICAL: '7天内到期',
  WARNING: '30天内到期',
  NOTICE: '关注',
}

/**
 * 拣货路径排序（ピッキング順路）：温区顺序 常温→冷蔵→冷凍（冷链最后拣、少暴露），
 * 通道内蛇形（S形）：奇数通道 bay 升序、偶数通道 bay 降序，减少回头路；同 bay 低层优先。
 */
const ZONE_ORDER: Record<TempZone, number> = { AMBIENT: 0, CHILLED: 1, FROZEN: 2 }
export function sortPickingPath(tasks: TaskItem[]): TaskItem[] {
  return [...tasks]
    .sort((a, b) => {
      if (ZONE_ORDER[a.zone] !== ZONE_ORDER[b.zone]) return ZONE_ORDER[a.zone] - ZONE_ORDER[b.zone]
      if (a.aisle !== b.aisle) return a.aisle - b.aisle
      const dir = a.aisle % 2 === 1 ? 1 : -1
      if (a.bay !== b.bay) return (a.bay - b.bay) * dir
      return a.level - b.level
    })
    .map((t, i) => ({ ...t, seq: i + 1 }))
}

/**
 * 上架推荐（入庫・棚入れ推奨）：同温区、未冻结/未禁用、剩余容量够放；
 * 优先同 SKU 已有库位（合并存放），其次占用率适中（40-80%，避免太碎），最后空位。
 * 返回推荐库位与理由，找不到返回 null。
 */
export function recommendPutaway(
  locations: LocationItem[],
  skuCode: string,
  zone: TempZone,
  qty: number,
): { location: LocationItem; reason: string } | null {
  const candidates = locations.filter(
    (l) => l.zone === zone && l.status !== 'FROZEN' && l.status !== 'BLOCKED' && !l.frozen
      && l.capacity - l.usedQty >= qty,
  )
  if (!candidates.length) return null
  const sameSku = candidates
    .filter((l) => l.skuCode === skuCode)
    .sort((a, b) => occupancy(b) - occupancy(a))
  if (sameSku.length) return { location: sameSku[0], reason: '同SKU合并存放，减少拆分库位' }
  const mid = candidates
    .filter((l) => occupancy(l) >= 40 && occupancy(l) <= 80)
    .sort((a, b) => occupancy(b) - occupancy(a))
  if (mid.length) return { location: mid[0], reason: '占用率适中，填充既有库位' }
  const empty = candidates.filter((l) => occupancy(l) === 0).sort((a, b) => a.aisle - b.aisle || a.bay - b.bay)
  if (empty.length) return { location: empty[0], reason: '空库位，按通道顺序就近上架' }
  const rest = [...candidates].sort((a, b) => occupancy(a) - occupancy(b))
  return { location: rest[0], reason: '剩余容量充足的库位' }
}

/** 盘点差异：实盘-账面，未录入返回 null。 */
export function stocktakeDiff(line: StocktakeLine): number | null {
  if (line.countedQty === null || line.countedQty === undefined) return null
  return line.countedQty - line.bookQty
}

export function stocktakeSummary(lines: StocktakeLine[]) {
  let counted = 0
  let diffLines = 0
  let diffQty = 0
  for (const l of lines) {
    const d = stocktakeDiff(l)
    if (d === null) continue
    counted++
    if (d !== 0) diffLines++
    diffQty += d
  }
  return { total: lines.length, counted, diffLines, diffQty }
}

/**
 * 扫码内容解析：支持纯棚番（A-03-12-2）、纯SKU（SKU-1001）、
 * 以及「LOC:A-03-12-2」「SKU:SKU-1001|BATCH:B2026...」这类带前缀二维码。
 */
export function parseScan(raw: string): { kind: 'location' | 'sku' | 'unknown'; value: string; batchNo?: string } {
  const s = raw.trim()
  if (!s) return { kind: 'unknown', value: '' }
  const parts = s.split('|').map((p) => p.trim())
  let batchNo: string | undefined
  for (const p of parts) {
    const m = p.match(/^BATCH[:=](.+)$/i)
    if (m) batchNo = m[1]
  }
  const head = parts[0]
  const locM = head.match(/^(?:LOC|LOCATION|棚番)[:=](.+)$/i)
  if (locM) return { kind: 'location', value: locM[1].toUpperCase(), batchNo }
  const skuM = head.match(/^(?:SKU|ITEM|商品)[:=](.+)$/i)
  if (skuM) return { kind: 'sku', value: skuM[1].toUpperCase(), batchNo }
  if (/^[A-Z]-\d{2}-\d{2}-\d$/.test(head.toUpperCase())) return { kind: 'location', value: head.toUpperCase(), batchNo }
  if (/^SKU[-_]?\w+$/i.test(head)) return { kind: 'sku', value: head.toUpperCase(), batchNo }
  return { kind: 'unknown', value: s, batchNo }
}

/** 扫码是否与任务匹配：扫棚番须等于任务棚番，扫SKU须等于任务SKU。 */
export function scanMatchesTask(raw: string, task: Pick<TaskItem, 'locationCode' | 'skuCode'>): boolean {
  const p = parseScan(raw)
  if (p.kind === 'location') return p.value === task.locationCode.toUpperCase()
  if (p.kind === 'sku') return p.value === task.skuCode.toUpperCase()
  return false
}

export const TASK_TYPE_LABEL: Record<TaskItem['type'], string> = {
  PICKING: '拣货（ピッキング）',
  PUTAWAY: '上架（棚入れ）',
  REPLENISH: '补货（補充）',
  COUNT: '盘点（棚卸）',
  MOVE: '移库（移動）',
}

export const STATUS_LABEL: Record<string, string> = {
  EMPTY: '空位', OCCUPIED: '占用', FULL: '满位', FROZEN: '冻结', BLOCKED: '禁用',
  PENDING: '待处理', RECEIVING: '收货中', RECEIVED: '已收货', PUTAWAY: '上架中', DONE: '完成',
  CANCELLED: '已取消', DRAFT: '草稿', RELEASED: '已发布', PICKING: '拣货中',
  DOING: '作业中', SHORTAGE: '缺货', COUNTING: '盘点中', REVIEW: '待审核', APPROVED: '已审核',
}
