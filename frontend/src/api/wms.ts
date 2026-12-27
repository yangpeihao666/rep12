// WMS 接口层：端点与后端契约一一对应（8087，/api 前缀），每个端点带 mock 降级。
import { request } from './client'
import { mockApi } from './mock'
import type {
  Dashboard, ExpiryAlert, InboundOrder, LocationItem, LocationMap, LoginResult,
  Performance, Stocktake, TaskItem, TempZone, Wave,
} from '../types'

export const wmsApi = {
  login: (username: string, password: string) =>
    request<LoginResult>('POST', '/api/auth/login', { username, password },
      () => mockApi.login(username, password)),

  dashboard: () =>
    request<Dashboard>('GET', '/api/dashboard', undefined, () => mockApi.dashboard()),

  locations: (params?: { zone?: string; status?: string; keyword?: string }) => {
    const qs = new URLSearchParams()
    if (params?.zone) qs.set('zone', params.zone)
    if (params?.status) qs.set('status', params.status)
    if (params?.keyword) qs.set('keyword', params.keyword)
    const suffix = qs.toString() ? `?${qs.toString()}` : ''
    return request<LocationItem[]>('GET', `/api/locations${suffix}`, undefined,
      () => mockApi.locations(params))
  },

  locationMap: () =>
    request<LocationMap>('GET', '/api/locations/map', undefined, () => mockApi.locationMap()),

  inboundOrders: () =>
    request<InboundOrder[]>('GET', '/api/inbound/orders', undefined, () => mockApi.inboundOrders()),

  createInbound: (body: { supplierName: string; skuCode: string; qty: number }) =>
    request<InboundOrder>('POST', '/api/inbound/orders', body, () => mockApi.createInbound(body)),

  receiveInbound: (id: number, body?: { lines?: Array<{ lineId: number; qty: number }> }) =>
    request<InboundOrder>('POST', `/api/inbound/orders/${id}/receive`, body ?? {},
      () => mockApi.receiveInbound(id, body)),

  putawayInbound: (id: number) =>
    request<InboundOrder>('POST', `/api/inbound/orders/${id}/putaway`, {},
      () => mockApi.putawayInbound(id)),

  tasks: () =>
    request<TaskItem[]>('GET', '/api/tasks', undefined, () => mockApi.tasks()),

  confirmTask: (id: number, body?: { qty?: number; scanCode?: string }) =>
    request<TaskItem>('POST', `/api/tasks/${id}/confirm`, body ?? {},
      () => mockApi.confirmTask(id, body)),

  shortageTask: (id: number, body?: { reason?: string; actualQty?: number }) =>
    request<TaskItem>('POST', `/api/tasks/${id}/shortage`, body ?? {},
      () => mockApi.shortageTask(id, body)),

  waves: () =>
    request<Wave[]>('GET', '/api/waves', undefined, () => mockApi.waves()),

  generateWave: (body?: { strategy?: string }) =>
    request<Wave>('POST', '/api/waves/generate', body ?? {}, () => mockApi.generateWave(body)),

  releaseWave: (id: number) =>
    request<Wave>('POST', `/api/waves/${id}/release`, {}, () => mockApi.releaseWave(id)),

  completeWave: (id: number) =>
    request<Wave>('POST', `/api/waves/${id}/complete`, {}, () => mockApi.completeWave(id)),

  stocktakes: () =>
    request<Stocktake[]>('GET', '/api/stocktakes', undefined, () => mockApi.stocktakes()),

  createStocktake: (body?: { scope?: string; zone?: TempZone }) =>
    request<Stocktake>('POST', '/api/stocktakes', body ?? {}, () => mockApi.createStocktake(body)),

  countStocktake: (id: number, body: { lines: Array<{ lineId: number; countedQty: number }> }) =>
    request<Stocktake>('POST', `/api/stocktakes/${id}/count`, body,
      () => mockApi.countStocktake(id, body)),

  approveStocktake: (id: number) =>
    request<Stocktake>('POST', `/api/stocktakes/${id}/approve`, {},
      () => mockApi.approveStocktake(id)),

  moveInventory: (body: { fromLocationCode: string; toLocationCode: string; qty: number }) =>
    request('POST', '/api/inventory/move', body, () => mockApi.moveInventory(body)),

  replenishInventory: (body: { locationCode: string; qty: number }) =>
    request<LocationItem>('POST', '/api/inventory/replenish', body,
      () => mockApi.replenishInventory(body)),

  freezeInventory: (body: { locationCode: string }) =>
    request<LocationItem>('POST', '/api/inventory/freeze', body,
      () => mockApi.freezeInventory(body)),

  unfreezeInventory: (body: { locationCode: string }) =>
    request<LocationItem>('POST', '/api/inventory/unfreeze', body,
      () => mockApi.unfreezeInventory(body)),

  expiryAlerts: () =>
    request<ExpiryAlert[]>('GET', '/api/alerts/expiry', undefined, () => mockApi.expiryAlerts()),

  performance: () =>
    request<Performance>('GET', '/api/performance', undefined, () => mockApi.performance()),
}
