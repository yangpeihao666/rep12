<script setup lang="ts">
// 作业任务（管理端）：全部任务筛选、确认完成、缺货登记；PDA 端同数据推进。
import { computed, onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { STATUS_LABEL, TASK_TYPE_LABEL, ZONE_SHORT } from '../logic/wms'
import { useAuthStore } from '../stores/auth'
import type { TaskItem } from '../types'

const auth = useAuthStore()
const tasks = ref<TaskItem[]>([])
const typeFilter = ref('')
const statusFilter = ref('')
const message = ref('')
const error = ref('')

const filtered = computed(() => tasks.value.filter((t) =>
  (!typeFilter.value || t.type === typeFilter.value)
  && (!statusFilter.value || t.status === statusFilter.value)))

async function load() {
  try {
    tasks.value = await wmsApi.tasks()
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

onMounted(load)
</script>

<template>
  <div class="page-head">
    <div>
      <h1>作业任务 <span class="jp">作業タスク</span></h1>
      <div class="sub">拣货／上架／补货／盘点任务总览，作业员在 PDA 端扫码推进</div>
    </div>
  </div>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <div class="toolbar">
    <select v-model="typeFilter">
      <option value="">全部类型</option>
      <option value="PICKING">拣货（ピッキング）</option>
      <option value="PUTAWAY">上架（棚入れ）</option>
      <option value="REPLENISH">补货（補充）</option>
      <option value="COUNT">盘点（棚卸）</option>
    </select>
    <select v-model="statusFilter">
      <option value="">全部状态</option>
      <option value="PENDING">待处理</option>
      <option value="DONE">完成</option>
      <option value="SHORTAGE">缺货</option>
    </select>
    <span class="hint">{{ filtered.length }} 个任务</span>
  </div>

  <section class="card">
    <table>
      <thead><tr><th>任务号</th><th>类型</th><th>棚番</th><th>商品</th><th>数量</th><th>波次</th><th>作业员</th><th>状态</th><th>操作</th></tr></thead>
      <tbody>
        <tr v-for="t in filtered" :key="t.id">
          <td>{{ t.taskNo }}</td>
          <td>{{ TASK_TYPE_LABEL[t.type] }}</td>
          <td><b>{{ t.locationCode }}</b> <span class="hint">{{ ZONE_SHORT[t.zone] }}</span></td>
          <td>{{ t.skuName }} <span class="hint">{{ t.skuCode }}</span></td>
          <td>{{ t.doneQty }}/{{ t.qty }}</td>
          <td>{{ t.waveNo || '-' }}</td>
          <td>{{ t.assignee || '-' }}</td>
          <td><span class="tag" :class="t.status === 'DONE' ? 'ok' : t.status === 'SHORTAGE' ? 'danger' : 'warn'">
            {{ STATUS_LABEL[t.status] || t.status }}</span></td>
          <td>
            <template v-if="!auth.isViewer && t.status === 'PENDING'">
              <button class="btn primary" @click="act(() => wmsApi.confirmTask(t.id, { qty: t.qty }), `${t.taskNo} 已确认完成`)">确认</button>
              <button class="btn danger" style="margin-left:6px"
                @click="act(() => wmsApi.shortageTask(t.id, { reason: '库位无货', actualQty: 0 }), `${t.taskNo} 已登记缺货`)">缺货</button>
            </template>
          </td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
