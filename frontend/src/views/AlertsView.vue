<script setup lang="ts">
// 效期预警（賞味期限アラート）：按剩余天数分级筛选，先到期先出（FEFO）提示。
import { computed, onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { EXPIRY_LABEL } from '../logic/wms'
import type { ExpiryAlert } from '../types'

const alerts = ref<ExpiryAlert[]>([])
const maxDays = ref(30)
const error = ref('')

const filtered = computed(() => alerts.value.filter((a) => a.daysLeft <= maxDays.value))
const counts = computed(() => ({
  expired: alerts.value.filter((a) => a.level === 'EXPIRED').length,
  critical: alerts.value.filter((a) => a.level === 'CRITICAL').length,
  warning: alerts.value.filter((a) => a.level === 'WARNING').length,
}))

onMounted(async () => {
  try {
    alerts.value = await wmsApi.expiryAlerts()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
})
</script>

<template>
  <div class="page-head">
    <div>
      <h1>效期预警 <span class="jp">賞味期限アラート</span></h1>
      <div class="sub">先到期先出（FEFO）：临期批次优先安排出庫，过期批次冻结待处理</div>
    </div>
  </div>
  <p v-if="error" class="error">{{ error }}</p>

  <div class="grid cols-4">
    <div class="stat"><div class="num" style="color:var(--danger)">{{ counts.expired }}</div><div class="label">已过期</div></div>
    <div class="stat"><div class="num" style="color:var(--warn)">{{ counts.critical }}</div><div class="label">7天内到期</div></div>
    <div class="stat"><div class="num">{{ counts.warning }}</div><div class="label">30天内到期</div></div>
    <div class="stat">
      <div class="label" style="margin-bottom:8px">筛选范围</div>
      <select v-model.number="maxDays">
        <option :value="0">已过期</option>
        <option :value="7">7天内</option>
        <option :value="14">14天内</option>
        <option :value="30">30天内</option>
      </select>
    </div>
  </div>

  <section class="card" style="margin-top:16px">
    <h2>预警明细（{{ filtered.length }} 条，按剩余天数升序）</h2>
    <table>
      <thead><tr><th>等级</th><th>商品</th><th>棚番</th><th>批次</th><th>效期</th><th>剩余天数</th><th>库存</th><th>建议</th></tr></thead>
      <tbody>
        <tr v-for="a in filtered" :key="a.id">
          <td><span class="tag" :class="a.level === 'EXPIRED' || a.level === 'CRITICAL' ? 'danger' : 'warn'">
            {{ EXPIRY_LABEL[a.level] }}</span></td>
          <td>{{ a.skuName }} <span class="hint">{{ a.skuCode }}</span></td>
          <td><b>{{ a.locationCode }}</b></td>
          <td>{{ a.batchNo }}</td>
          <td>{{ a.expiryDate }}</td>
          <td><b>{{ a.daysLeft }}</b> 天</td>
          <td>{{ a.qty }}</td>
          <td>{{ a.level === 'EXPIRED' ? '冻结并报废处理' : a.level === 'CRITICAL' ? '优先出庫/促销消化' : '纳入 FEFO 出庫顺序' }}</td>
        </tr>
        <tr v-if="!filtered.length"><td colspan="8" class="hint">该范围内无预警</td></tr>
      </tbody>
    </table>
  </section>
</template>
