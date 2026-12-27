<script setup lang="ts">
// PDA 任务列表：大卡片按路径顺序展示待作业任务，点击进入扫码作业。
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { wmsApi } from '../api/wms'
import { STATUS_LABEL, TASK_TYPE_LABEL, ZONE_SHORT } from '../logic/wms'
import type { TaskItem } from '../types'

const router = useRouter()
const tasks = ref<TaskItem[]>([])
const error = ref('')

const pending = computed(() => tasks.value.filter((t) => t.status === 'PENDING' || t.status === 'DOING'))
const doneCount = computed(() => tasks.value.filter((t) => t.status === 'DONE').length)
const shortageCount = computed(() => tasks.value.filter((t) => t.status === 'SHORTAGE').length)

onMounted(async () => {
  try {
    tasks.value = await wmsApi.tasks()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
})
</script>

<template>
  <h1 style="margin-bottom:6px">我的任务 <span class="jp">作業リスト</span></h1>
  <p class="progress">
    待作业 <b>{{ pending.length }}</b> · 已完成 {{ doneCount }} · 缺货 {{ shortageCount }}
  </p>
  <p v-if="error" class="error">{{ error }}</p>

  <button v-if="pending.length" class="btn accent big-btn" style="margin-bottom:16px"
          @click="router.push('/pda/scan')">
    开始扫码作业（{{ pending.length }} 件待办）
  </button>
  <p v-else class="ok-msg" style="font-size:18px">全部任务已完成，辛苦了。</p>

  <article v-for="(t, i) in pending" :key="t.id" class="task-card" :class="{ current: i === 0 }">
    <div style="display:flex;justify-content:space-between;align-items:center">
      <span class="tag info">{{ TASK_TYPE_LABEL[t.type] }}</span>
      <span class="hint">{{ t.taskNo }}{{ t.waveNo ? ' · ' + t.waveNo : '' }}</span>
    </div>
    <div class="loc">{{ t.locationCode }} <span class="jp">{{ ZONE_SHORT[t.zone] }}区</span></div>
    <div class="sku">{{ t.skuName }}（{{ t.skuCode }}）× <b>{{ t.qty }}</b></div>
    <div class="hint">批次 {{ t.batchNo || '-' }} · 效期 {{ t.expiryDate || '-' }}</div>
    <button class="btn primary big-btn" style="margin-top:12px"
            @click="router.push({ path: '/pda/scan', query: { taskId: t.id } })">
      {{ i === 0 ? '作业此任务' : '跳到此任务' }}
    </button>
  </article>

  <template v-if="tasks.some((t) => t.status === 'DONE' || t.status === 'SHORTAGE')">
    <h2 style="margin-top:20px">已处理</h2>
    <article v-for="t in tasks.filter((t) => t.status === 'DONE' || t.status === 'SHORTAGE')" :key="t.id"
             class="task-card" style="opacity:.65">
      <span class="tag" :class="t.status === 'DONE' ? 'ok' : 'danger'">{{ STATUS_LABEL[t.status] }}</span>
      <b style="margin-left:8px">{{ t.locationCode }}</b> {{ t.skuName }} × {{ t.doneQty }}/{{ t.qty }}
    </article>
  </template>
</template>
