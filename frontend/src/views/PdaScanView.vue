<script setup lang="ts">
// PDA 扫码作业（スキャン作業）：扫棚番/SKU 校验 → 数量确认 → 推进下一任务；
// 缺货登记（欠品登録）选原因+实有数。摄像头扫码见 ScanBox，降级手输/扫码枪。
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { wmsApi } from '../api/wms'
import ScanBox from '../components/ScanBox.vue'
import { parseScan, scanMatchesTask, TASK_TYPE_LABEL, ZONE_SHORT } from '../logic/wms'
import type { TaskItem } from '../types'

const route = useRoute()
const router = useRouter()
const tasks = ref<TaskItem[]>([])
const currentId = ref<number | null>(null)
const scanned = ref(false)
const qty = ref(0)
const message = ref('')
const error = ref('')
const showShortage = ref(false)
const shortageReason = ref('库位无货')
const actualQty = ref(0)

const pending = computed(() => tasks.value.filter((t) => t.status === 'PENDING' || t.status === 'DOING'))
const current = computed(() => pending.value.find((t) => t.id === currentId.value) || pending.value[0] || null)
const doneCount = computed(() => tasks.value.filter((t) => t.status === 'DONE').length)

function focusTask(task: TaskItem | null) {
  currentId.value = task?.id ?? null
  scanned.value = false
  showShortage.value = false
  qty.value = task?.qty ?? 0
  actualQty.value = 0
}

async function load() {
  try {
    tasks.value = await wmsApi.tasks()
    const wanted = Number(route.query.taskId)
    focusTask(pending.value.find((t) => t.id === wanted) || pending.value[0] || null)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

function onScan(code: string) {
  error.value = ''; message.value = ''
  if (!current.value) return
  const parsed = parseScan(code)
  if (scanMatchesTask(code, current.value)) {
    scanned.value = true
    message.value = `扫码校验通过（${parsed.kind === 'location' ? '棚番' : 'SKU'} ${parsed.value}），请确认数量`
  } else {
    scanned.value = false
    error.value = `扫码不匹配：扫到「${code}」，本任务应为棚番 ${current.value.locationCode} 或 SKU ${current.value.skuCode}，请核对库位`
  }
}

async function confirm() {
  if (!current.value) return
  error.value = ''
  try {
    const taskNo = current.value.taskNo
    await wmsApi.confirmTask(current.value.id, { qty: qty.value, scanCode: current.value.locationCode })
    tasks.value = await wmsApi.tasks()
    focusTask(pending.value[0] || null)
    message.value = current.value
      ? `${taskNo} 已完成，下一任务：${current.value.locationCode} ${current.value.skuName}`
      : `${taskNo} 已完成，全部任务结束`
  } catch (e) {
    error.value = e instanceof Error ? e.message : '确认失败'
  }
}

async function shortage() {
  if (!current.value) return
  error.value = ''
  try {
    const taskNo = current.value.taskNo
    await wmsApi.shortageTask(current.value.id, { reason: shortageReason.value, actualQty: actualQty.value })
    tasks.value = await wmsApi.tasks()
    focusTask(pending.value[0] || null)
    message.value = `${taskNo} 已登记缺货（${shortageReason.value}，实有 ${actualQty.value}），已推进下一任务`
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登记失败'
  }
}

onMounted(load)
</script>

<template>
  <h1 style="margin-bottom:6px">扫码作业 <span class="jp">スキャン作業</span></h1>
  <p class="progress">待作业 {{ pending.length }} · 已完成 {{ doneCount }}</p>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <template v-if="current">
    <article class="task-card current">
      <div style="display:flex;justify-content:space-between;align-items:center">
        <span class="tag info">{{ TASK_TYPE_LABEL[current.type] }}</span>
        <span class="hint">{{ current.taskNo }}{{ current.waveNo ? ' · ' + current.waveNo : '' }}</span>
      </div>
      <div class="loc">{{ current.locationCode }} <span class="jp">{{ ZONE_SHORT[current.zone] }}区 棚番</span></div>
      <div class="sku">{{ current.skuName }}（{{ current.skuCode }}）</div>
      <div class="hint">批次 {{ current.batchNo || '-' }} · 效期 {{ current.expiryDate || '-' }} · 应作业 {{ current.qty }} 件</div>
    </article>

    <h2>1. 扫码校验（棚番或SKU）</h2>
    <ScanBox big @scan="onScan" />
    <p v-if="scanned" class="ok-msg">✓ 已扫码校验</p>
    <p v-else class="hint">未扫码也可确认（演示），现场作业请先扫码防错拣</p>

    <h2 style="margin-top:18px">2. 确认数量</h2>
    <div class="qty-row">
      <button type="button" @click="qty = Math.max(0, qty - 1)">−</button>
      <input v-model.number="qty" type="number" min="0" />
      <button type="button" @click="qty++">＋</button>
      <span class="hint">/ 应作业 {{ current.qty }}</span>
    </div>
    <button class="btn primary big-btn" @click="confirm">确认完成，下一任务</button>

    <button class="btn danger big-btn" style="margin-top:12px" @click="showShortage = !showShortage">
      缺货登记（欠品登録）
    </button>
    <div v-if="showShortage" class="card" style="margin-top:12px">
      <label class="hint">缺货原因</label>
      <select v-model="shortageReason" style="width:100%;padding:14px;font-size:17px;margin:6px 0 12px">
        <option>库位无货</option>
        <option>数量不足</option>
        <option>商品破损</option>
        <option>效期过期不可出</option>
        <option>棚番找不到</option>
      </select>
      <label class="hint">库位实有数量</label>
      <div class="qty-row">
        <button type="button" @click="actualQty = Math.max(0, actualQty - 1)">−</button>
        <input v-model.number="actualQty" type="number" min="0" />
        <button type="button" @click="actualQty++">＋</button>
      </div>
      <button class="btn danger big-btn" @click="shortage">提交缺货登记</button>
    </div>
  </template>

  <template v-else>
    <p class="ok-msg" style="font-size:20px;margin:24px 0">全部任务已完成，辛苦了。</p>
    <button class="btn primary big-btn" @click="router.push('/pda')">返回任务列表</button>
  </template>
</template>
