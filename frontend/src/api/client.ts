// API 客户端：信封 {code,msg,data}，code 为 1（后端）/0/200 视为成功。
// 后端不可用（网络错误 / 代理 502/503/504 / 代理500空响应等非 JSON）时自动降级 mock 演示数据，
// 并置 demoMode 标志，页面据此标注「演示数据」；业务错误（code 非成功）不降级、直接抛错。
import { reactive } from 'vue'
import type { ApiEnvelope } from '../types'

export const apiState = reactive({ demoMode: false, lastError: '' })

export class ApiError extends Error {
  code: number
  constructor(code: number, msg: string) {
    super(msg)
    this.code = code
  }
}

/** 后端字段别名归一：后端以 code/zoneLabel/levelNo 等命名，前端类型以语义名为主。 */
function normalize(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(normalize)
  if (!value || typeof value !== 'object') return value
  const src = value as Record<string, unknown>
  const out: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(src)) out[k] = normalize(v)
  const alias: Record<string, string> = {
    locationTotal: 'totalLocations', locationOccupied: 'usedLocations',
    locationOccupancyRate: 'utilization', zoneLabel: 'zoneName',
    rack: 'bay', levelNo: 'level', capacityQty: 'capacity',
    fromLocationCode: 'locationCode', suggestedLocationCode: 'recommendedLocationCode',
  }
  for (const [from, to] of Object.entries(alias)) {
    if (out[to] === undefined && out[from] !== undefined) out[to] = out[from]
  }
  if (typeof out.code === 'string') {
    for (const k of ['orderNo', 'waveNo', 'stocktakeNo', 'taskNo']) {
      if (out[k] === undefined) out[k] = out.code
    }
  }
  if (out.role === 'warehouse-admin') out.role = 'admin'
  if (out.type === 'PICK') out.type = 'PICKING'
  if (out.zones === undefined && out.totalLocations !== undefined) out.zones = []
  return out
}

function token(): string {
  try {
    const raw = localStorage.getItem('wms-auth')
    return raw ? (JSON.parse(raw).token as string) || '' : ''
  } catch {
    return ''
  }
}

export async function request<T>(
  method: 'GET' | 'POST',
  path: string,
  body?: unknown,
  mockFallback?: () => T,
): Promise<T> {
  let res: Response
  try {
    res = await fetch(path, {
      method,
      headers: {
        'Content-Type': 'application/json',
        ...(token() ? { Authorization: `Bearer ${token()}` } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch (e) {
    // 网络层失败：后端未启动或不可达 → 降级演示数据
    if (mockFallback) {
      apiState.demoMode = true
      apiState.lastError = e instanceof Error ? e.message : String(e)
      return mockFallback()
    }
    throw e
  }
  if ([502, 503, 504].includes(res.status) && mockFallback) {
    apiState.demoMode = true
    apiState.lastError = `后端不可用（HTTP ${res.status}）`
    return mockFallback()
  }
  const text = await res.text()
  let envelope: ApiEnvelope<T>
  try {
    envelope = JSON.parse(text) as ApiEnvelope<T>
  } catch {
    if (mockFallback) {
      apiState.demoMode = true
      apiState.lastError = `后端响应非 JSON（HTTP ${res.status}）`
      return mockFallback()
    }
    throw new ApiError(res.status, `后端响应异常（HTTP ${res.status}）`)
  }
  if (![0, 1, 200].includes(envelope.code)) {
    throw new ApiError(envelope.code, envelope.msg || '请求失败')
  }
  apiState.demoMode = false
  return normalize(envelope.data) as T
}
