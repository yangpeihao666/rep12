<script setup lang="ts">
// 波次拣货（ウェーブ・ピッキング）：生成波次、发布、完成；
// 选中波次展示拣货路径顺序列表（温区→通道蛇形，冷链最后拣）。
import { computed, onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { sortPickingPath, STATUS_LABEL, ZONE_SHORT } from '../logic/wms'
import { useAuthStore } from '../stores/auth'
import type { TaskItem, Wave } from '../types'

const auth = useAuthStore()
const waves = ref<Wave[]>([])
const tasks = ref<TaskItem[]>([])
const strategy = ref('按门店路线合并')
const selectedWaveNo = ref('')
const message = ref('')
const error = ref('')

const pathTasks = computed(() =>
  sortPickingPath(tasks.value.filter((t) => t.waveNo === selectedWaveNo.value && t.type === 'PICKING')),
)

async function load() {
  try {
    ;[waves.value, tasks.value] = await Promise.all([wmsApi.waves(), wmsApi.tasks()])
    if (!selectedWaveNo.value && waves.value.length) selectedWaveNo.value = waves.value[0].waveNo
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

async function generate() {
  message.value = ''; error.value = ''
  try {
    const wave = await wmsApi.generateWave({ strategy: strategy.value })
    message.value = `波次 ${wave.waveNo} 已生成（${wave.taskCount} 个拣货任务），发布后 PDA 可作业`
    selectedWaveNo.value = wave.waveNo
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '生成失败'
  }
}

onMounted(load)
</script>

<template>
  <div class="page-head">
    <div>
      <h1>波次拣货 <span class="jp">ウェーブ／ピッキング</span></h1>
      <div class="sub">出庫订单合并成波次，路径按温区与通道蛇形排序</div>
    </div>
  </div>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <section v-if="!auth.isViewer" class="card">
    <h2>生成波次</h2>
    <div class="toolbar" style="margin:0">
      <select v-model="strategy">
        <option>按门店路线合并</option>
        <option>按温区分波</option>
        <option>按订单时效优先</option>
      </select>
      <button class="btn primary" @click="generate">生成波次</button>
      <span class="hint">生成后为草稿，发布（リリース）后作业员 PDA 收到任务</span>
    </div>
  </section>

  <section class="card">
    <h2>波次列表</h2>
    <table>
      <thead><tr><th>波次号</th><th>策略</th><th>状态</th><th>订单数</th><th>任务进度</th><th>创建时间</th><th>操作</th></tr></thead>
      <tbody>
        <tr v-for="w in waves" :key="w.id" class="clickable"
            :class="{ selected: w.waveNo === selectedWaveNo }" @click="selectedWaveNo = w.waveNo">
          <td><b>{{ w.waveNo }}</b></td>
          <td>{{ w.strategy }}</td>
          <td><span class="tag" :class="w.status === 'DONE' ? 'ok' : w.status === 'DRAFT' ? 'warn' : 'info'">
            {{ STATUS_LABEL[w.status] || w.status }}</span></td>
          <td>{{ w.orderCount }}</td>
          <td style="min-width:140px">
            {{ w.doneTaskCount }}/{{ w.taskCount }}
            <div class="bar"><i :style="{ width: (w.taskCount ? (w.doneTaskCount / w.taskCount) * 100 : 0) + '%' }"></i></div>
          </td>
          <td>{{ w.createdAt }}</td>
          <td @click.stop>
            <template v-if="!auth.isViewer">
              <button v-if="w.status === 'DRAFT'" class="btn primary"
                @click="act(() => wmsApi.releaseWave(w.id), `波次 ${w.waveNo} 已发布`)">发布</button>
              <button v-if="w.status === 'RELEASED' || w.status === 'PICKING'" class="btn"
                @click="act(() => wmsApi.completeWave(w.id), `波次 ${w.waveNo} 已完成`)">强制完成</button>
            </template>
          </td>
        </tr>
      </tbody>
    </table>
  </section>

  <section class="card">
    <h2>拣货路径顺序 <span class="jp">ピッキング順路</span>（{{ selectedWaveNo || '未选择波次' }}）</h2>
    <p class="hint">顺序规则：常温→冷蔵→冷凍（冷链最后拣），通道内蛇形减少回头路，低层优先。点击波次行切换。</p>
    <table v-if="pathTasks.length">
      <thead><tr><th>顺序</th><th>棚番</th><th>温区</th><th>商品</th><th>数量</th><th>批次/效期</th><th>状态</th></tr></thead>
      <tbody>
        <tr v-for="t in pathTasks" :key="t.id">
          <td><b>{{ t.seq }}</b></td>
          <td><b>{{ t.locationCode }}</b></td>
          <td>{{ ZONE_SHORT[t.zone] }}</td>
          <td>{{ t.skuName }} <span class="hint">{{ t.skuCode }}</span></td>
          <td>{{ t.doneQty }}/{{ t.qty }}</td>
          <td>{{ t.batchNo || '-' }} / {{ t.expiryDate || '-' }}</td>
          <td><span class="tag" :class="t.status === 'DONE' ? 'ok' : t.status === 'SHORTAGE' ? 'danger' : 'warn'">
            {{ STATUS_LABEL[t.status] || t.status }}</span></td>
        </tr>
      </tbody>
    </table>
    <p v-else class="hint">该波次暂无拣货任务（草稿波次生成时即带任务；若后端延迟生成，发布后刷新）</p>
  </section>
</template>
