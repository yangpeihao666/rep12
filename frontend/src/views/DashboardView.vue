<script setup lang="ts">
// 总览看板：库位利用率、三温区占用、待办（入库/任务/波次/效期预警）。
import { onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { ZONE_SHORT } from '../logic/wms'
import type { Dashboard } from '../types'

const data = ref<Dashboard | null>(null)
const error = ref('')

onMounted(async () => {
  try {
    data.value = await wmsApi.dashboard()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
})
</script>

<template>
  <div class="page-head">
    <div>
      <h1>总览看板 <span class="jp">倉庫ダッシュボード</span></h1>
      <div class="sub">三温区（常温／冷蔵／冷凍）库位与今日作业概览</div>
    </div>
  </div>
  <p v-if="error" class="error">{{ error }}</p>
  <template v-if="data">
    <div class="grid cols-4">
      <div class="stat"><div class="num">{{ data.utilization }}%</div><div class="label">库位利用率（{{ data.usedLocations }}/{{ data.totalLocations }} 棚番）</div></div>
      <div class="stat"><div class="num">{{ data.stockQty.toLocaleString() }}</div><div class="label">在库总件数 · {{ data.skuCount }} 个 SKU</div></div>
      <div class="stat"><div class="num">{{ data.todayInboundQty }} / {{ data.todayOutboundQty }}</div><div class="label">今日入庫 / 出庫 件数</div></div>
      <div class="stat"><div class="num" :style="{ color: data.expiryAlerts ? 'var(--danger)' : 'var(--green)' }">{{ data.expiryAlerts }}</div><div class="label">效期预警（30天内）</div></div>
    </div>
    <div class="grid cols-2" style="margin-top:16px">
      <section class="card">
        <h2>三温区占用</h2>
        <div v-for="z in data.zones" :key="z.zone" style="margin-bottom:14px">
          <div style="display:flex;justify-content:space-between;font-size:14px;margin-bottom:5px">
            <span>{{ z.zoneName }}（{{ ZONE_SHORT[z.zone] }}）</span>
            <span>{{ z.usedLocations }}/{{ z.totalLocations }} · {{ z.utilization }}%</span>
          </div>
          <div class="bar" :class="{ hot: z.utilization >= 85 }"><i :style="{ width: z.utilization + '%' }"></i></div>
        </div>
        <RouterLink to="/admin/locations">查看库位地图（棚番マップ）→</RouterLink>
      </section>
      <section class="card">
        <h2>待办事项</h2>
        <table>
          <tbody>
            <tr><td>待处理入库单（入庫）</td><td><b>{{ data.pendingInbound }}</b></td><td><RouterLink to="/admin/inbound">去处理</RouterLink></td></tr>
            <tr><td>待作业任务</td><td><b>{{ data.pendingTasks }}</b></td><td><RouterLink to="/admin/tasks">去处理</RouterLink></td></tr>
            <tr><td>进行中波次（ピッキング）</td><td><b>{{ data.activeWaves }}</b></td><td><RouterLink to="/admin/waves">去处理</RouterLink></td></tr>
            <tr><td>效期预警</td><td><b>{{ data.expiryAlerts }}</b></td><td><RouterLink to="/admin/alerts">去处理</RouterLink></td></tr>
          </tbody>
        </table>
      </section>
    </div>
  </template>
  <p v-else-if="!error" class="hint">加载中…</p>
</template>
