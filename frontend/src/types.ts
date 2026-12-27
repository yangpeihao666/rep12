// WMS 前端类型定义：与后端契约信封 {code,msg,data} 对齐。
// 字段命名以契约端点语义为准；后端字段增减时页面以可选字段兜底展示。
export type Role = 'admin' | 'operator' | 'viewer'
export type TempZone = 'AMBIENT' | 'CHILLED' | 'FROZEN' // 常温 / 冷蔵 / 冷凍
export type LocationStatus = 'EMPTY' | 'OCCUPIED' | 'FULL' | 'FROZEN' | 'BLOCKED'
export type InboundStatus = 'PENDING' | 'RECEIVING' | 'RECEIVED' | 'PUTAWAY' | 'DONE' | 'CANCELLED'
export type WaveStatus = 'DRAFT' | 'RELEASED' | 'PICKING' | 'DONE' | 'CANCELLED'
export type TaskType = 'PICKING' | 'PUTAWAY' | 'REPLENISH' | 'COUNT' | 'MOVE'
export type TaskStatus = 'PENDING' | 'DOING' | 'DONE' | 'SHORTAGE' | 'CANCELLED'
export type StocktakeStatus = 'DRAFT' | 'COUNTING' | 'REVIEW' | 'APPROVED' | 'CANCELLED'

export interface ApiEnvelope<T> { code: number; msg: string; data: T }

export interface LoginResult {
  token: string
  username: string
  displayName?: string
  role: Role
}

export interface ZoneStat {
  zone: TempZone
  zoneName: string
  totalLocations: number
  usedLocations: number
  utilization: number // 0-100
}

export interface Dashboard {
  totalLocations: number
  usedLocations: number
  utilization: number
  skuCount: number
  stockQty: number
  pendingInbound: number
  pendingTasks: number
  activeWaves: number
  expiryAlerts: number
  zones: ZoneStat[]
  todayInboundQty: number
  todayOutboundQty: number
}

export interface LocationItem {
  id: number
  code: string // 棚番，如 A-03-12-2
  zone: TempZone
  zoneName: string
  aisle: number
  bay: number
  level: number
  status: LocationStatus
  capacity: number
  usedQty: number
  skuCode?: string
  skuName?: string
  batchNo?: string
  expiryDate?: string
  frozen?: boolean
}

export interface LocationMap {
  zones: Array<{ zone: TempZone; zoneName: string; locations: LocationItem[] }>
}

export interface InboundLine {
  id: number
  skuCode: string
  skuName: string
  zone: TempZone
  planQty: number
  receivedQty: number
  putawayQty: number
  batchNo?: string
  expiryDate?: string
  recommendedLocationCode?: string
  recommendReason?: string
}

export interface InboundOrder {
  id: number
  orderNo: string
  supplierName: string
  status: InboundStatus
  eta?: string
  createdAt: string
  lines: InboundLine[]
}

export interface Wave {
  id: number
  waveNo: string
  status: WaveStatus
  strategy: string
  orderCount: number
  taskCount: number
  doneTaskCount: number
  createdAt: string
  releasedAt?: string
}

export interface TaskItem {
  id: number
  taskNo: string
  type: TaskType
  status: TaskStatus
  waveNo?: string
  locationCode: string // 棚番
  zone: TempZone
  aisle: number
  bay: number
  level: number
  skuCode: string
  skuName: string
  qty: number
  doneQty: number
  batchNo?: string
  expiryDate?: string
  assignee?: string
  priority: number
  seq?: number // 拣货路径顺序
}

export interface StocktakeLine {
  id: number
  locationCode: string
  skuCode: string
  skuName: string
  bookQty: number
  countedQty?: number | null
  diffQty?: number
}

export interface Stocktake {
  id: number
  stocktakeNo: string
  status: StocktakeStatus
  scope: string
  createdAt: string
  lines: StocktakeLine[]
}

export interface ExpiryAlert {
  id: number
  skuCode: string
  skuName: string
  locationCode: string
  batchNo: string
  expiryDate: string
  daysLeft: number
  qty: number
  level: 'EXPIRED' | 'CRITICAL' | 'WARNING' | 'NOTICE'
}

export interface PerformanceRow {
  operator: string
  pickTasks: number
  pickQty: number
  putawayQty: number
  countQty: number
  shortageCount: number
  accuracy: number // 0-100
  avgMinutesPerTask: number
}

export interface Performance {
  date: string
  totalPickQty: number
  totalPutawayQty: number
  accuracy: number
  rows: PerformanceRow[]
}
