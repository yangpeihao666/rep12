<script setup lang="ts">
// 绩效（作業実績）：作业员拣货/上架/盘点量、准确率、缺货数与单均耗时。
import { computed, onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import type { Performance } from '../types'

const data = ref<Performance | null>(null)
const error = ref('')
const maxPick = computed(() => Math.max(1, ...(data.value?.rows.map((r) => r.pickQty) || [1])))

onMounted(async () => {
  try {
    data.value = await wmsApi.performance()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
})
</script>

<template>
  <div class="page-head">
    <div>
      <h1>绩效 <span class="jp">作業実績</span></h1>
      <div class="sub" v-if="data">{{ data.date }} 作业员实绩（ピッキング／棚入れ／棚卸）</div>
    </div>
  </div>
  <p v-if="error" class="error">{{ error }}</p>
  <template v-if="data">
    <div class="grid cols-4">
      <div class="stat"><div class="num">{{ data.totalPickQty }}</div><div class="label">今日拣货件数</div></div>
      <div class="stat"><div class="num">{{ data.totalPutawayQty }}</div><div class="label">今日上架件数</div></div>
      <div class="stat"><div class="num">{{ data.accuracy }}%</div><div class="label">平均作业准确率</div></div>
      <div class="stat"><div class="num">{{ data.rows.length }}</div><div class="label">出勤作业员</div></div>
    </div>
    <section class="card" style="margin-top:16px">
      <h2>作业员明细（按拣货量排序）</h2>
      <table>
        <thead><tr><th>作业员</th><th>拣货任务</th><th>拣货件数</th><th>上架件数</th><th>盘点行数</th><th>缺货登记</th><th>准确率</th><th>单均耗时</th></tr></thead>
        <tbody>
          <tr v-for="r in [...data.rows].sort((a, b) => b.pickQty - a.pickQty)" :key="r.operator">
            <td><b>{{ r.operator }}</b></td>
            <td>{{ r.pickTasks }}</td>
            <td style="min-width:160px">{{ r.pickQty }}
              <div class="bar"><i :style="{ width: (r.pickQty / maxPick) * 100 + '%' }"></i></div></td>
            <td>{{ r.putawayQty }}</td>
            <td>{{ r.countQty }}</td>
            <td><span class="tag" :class="r.shortageCount ? 'warn' : 'ok'">{{ r.shortageCount }}</span></td>
            <td>{{ r.accuracy }}%</td>
            <td>{{ r.avgMinutesPerTask }} 分钟</td>
          </tr>
        </tbody>
      </table>
    </section>
  </template>
  <p v-else-if="!error" class="hint">加载中…</p>
</template>
