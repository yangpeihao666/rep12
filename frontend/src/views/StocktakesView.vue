<script setup lang="ts">
// 盘点（棚卸）：新建盘点单、逐行录入实盘数、差异实时计算、审核入账。
import { onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { STATUS_LABEL, stocktakeDiff, stocktakeSummary } from '../logic/wms'
import { useAuthStore } from '../stores/auth'
import type { Stocktake, TempZone } from '../types'

const auth = useAuthStore()
const stocktakes = ref<Stocktake[]>([])
const zone = ref<TempZone>('CHILLED')
const message = ref('')
const error = ref('')
// 实盘录入暂存（lineId -> qty），提交时整单上报
const inputs = ref<Record<number, number>>({})

async function load() {
  try {
    stocktakes.value = await wmsApi.stocktakes()
    for (const st of stocktakes.value) {
      for (const l of st.lines) {
        if (l.countedQty !== null && l.countedQty !== undefined) inputs.value[l.id] = l.countedQty
      }
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function act(fn: () => Promise<unknown>, ok: string) {
  message.value = ''; error.value = ''
  try {
    await fn()
    message.value = ok
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败'
  }
}

function submitCount(st: Stocktake) {
  const lines = st.lines
    .filter((l) => inputs.value[l.id] !== undefined && inputs.value[l.id] !== null)
    .map((l) => ({ lineId: l.id, countedQty: Number(inputs.value[l.id]) }))
  if (!lines.length) {
    error.value = '请先录入至少一行实盘数'
    return
  }
  return act(() => wmsApi.countStocktake(st.id, { lines }), `${st.stocktakeNo} 实盘已提交`)
}

// 本地预览差异：优先用录入暂存，未录入用已提交值
function previewDiff(st: Stocktake, lineId: number): number | null {
  const line = st.lines.find((l) => l.id === lineId)!
  const v = inputs.value[lineId]
  if (v !== undefined && v !== null && !Number.isNaN(Number(v))) return Number(v) - line.bookQty
  return stocktakeDiff(line)
}

onMounted(load)
</script>

<template>
  <div class="page-head">
    <div>
      <h1>盘点 <span class="jp">棚卸</span></h1>
      <div class="sub">录入实盘数后差异（実棚−帳簿）实时显示，审核后调整库存</div>
    </div>
  </div>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <section v-if="!auth.isViewer" class="card">
    <h2>新建盘点单</h2>
    <div class="toolbar" style="margin:0">
      <select v-model="zone">
        <option value="AMBIENT">常温区</option>
        <option value="CHILLED">冷藏区（冷蔵）</option>
        <option value="FROZEN">冷冻区（冷凍）</option>
      </select>
      <button class="btn primary"
        @click="act(() => wmsApi.createStocktake({ zone }), '盘点单已创建')">
        按温区创建盘点</button>
    </div>
  </section>

  <section v-for="st in stocktakes" :key="st.id" class="card">
    <div class="toolbar" style="margin-bottom:8px">
      <b>{{ st.stocktakeNo }}</b>
      <span>{{ st.scope }}</span>
      <span class="tag" :class="st.status === 'APPROVED' ? 'ok' : st.status === 'REVIEW' ? 'warn' : 'info'">
        {{ STATUS_LABEL[st.status] || st.status }}</span>
      <span class="hint">
        已盘 {{ stocktakeSummary(st.lines).counted }}/{{ stocktakeSummary(st.lines).total }} 行 ·
        差异 {{ stocktakeSummary(st.lines).diffLines }} 行 · 净差异 {{ stocktakeSummary(st.lines).diffQty }} 件
      </span>
      <span class="spacer"></span>
      <template v-if="!auth.isViewer">
        <button v-if="st.status === 'COUNTING'" class="btn primary" @click="submitCount(st)">提交实盘</button>
        <button v-if="st.status === 'REVIEW'" class="btn accent"
          @click="act(() => wmsApi.approveStocktake(st.id), `${st.stocktakeNo} 已审核，库存按实盘调整`)">
          审核入账</button>
      </template>
    </div>
    <table>
      <thead><tr><th>棚番</th><th>商品</th><th>账面数</th><th>实盘录入</th><th>差异</th></tr></thead>
      <tbody>
        <tr v-for="line in st.lines" :key="line.id">
          <td><b>{{ line.locationCode }}</b></td>
          <td>{{ line.skuName }} <span class="hint">{{ line.skuCode }}</span></td>
          <td>{{ line.bookQty }}</td>
          <td>
            <input v-if="st.status === 'COUNTING' && !auth.isViewer" v-model.number="inputs[line.id]"
                   type="number" min="0" style="width:90px" placeholder="实盘数" />
            <span v-else>{{ line.countedQty ?? '未盘' }}</span>
          </td>
          <td>
            <template v-if="previewDiff(st, line.id) !== null">
              <span class="tag" :class="previewDiff(st, line.id) === 0 ? 'ok' : 'danger'">
                {{ previewDiff(st, line.id)! > 0 ? '+' : '' }}{{ previewDiff(st, line.id) }}
                {{ previewDiff(st, line.id) === 0 ? '一致' : previewDiff(st, line.id)! > 0 ? '盘盈' : '盘亏' }}
              </span>
            </template>
            <span v-else class="hint">-</span>
          </td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
