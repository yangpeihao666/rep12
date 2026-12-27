<script setup lang="ts">
// 入库管理（入庫）：新建入库单、收货录入实收数、上架推荐展示与确认上架（棚入れ）。
import { onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import { STATUS_LABEL, ZONE_SHORT } from '../logic/wms'
import { useAuthStore } from '../stores/auth'
import type { InboundOrder } from '../types'

const auth = useAuthStore()
const orders = ref<InboundOrder[]>([])
const message = ref('')
const error = ref('')
const supplierName = ref('')
const skuCode = ref('SKU-1001')
const qty = ref(40)
// 每行实收数录入（lineId -> qty），默认等于计划数
const receiveQty = ref<Record<number, number>>({})

const SKU_OPTIONS = [
  { code: 'SKU-1001', name: '越光米 10kg（常温）' },
  { code: 'SKU-2001', name: '牛乳 1L×12（冷蔵）' },
  { code: 'SKU-2003', name: '鸡腿肉 2kg（冷蔵）' },
  { code: 'SKU-3001', name: '冷冻薯条 2kg（冷凍）' },
  { code: 'SKU-3002', name: '冷冻饺子 50个（冷凍）' },
]

async function load() {
  try {
    orders.value = await wmsApi.inboundOrders()
    for (const o of orders.value) {
      for (const l of o.lines) {
        if (receiveQty.value[l.id] === undefined) receiveQty.value[l.id] = l.planQty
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

function receive(order: InboundOrder) {
  const lines = order.lines.map((l) => ({ lineId: l.id, qty: receiveQty.value[l.id] ?? l.planQty }))
  return act(() => wmsApi.receiveInbound(order.id, { lines }), `${order.orderNo} 已收货，请按推荐棚番上架`)
}

onMounted(load)
</script>

<template>
  <div class="page-head">
    <div>
      <h1>入库管理 <span class="jp">入庫・検品・棚入れ</span></h1>
      <div class="sub">收货后系统按温区/同SKU合并/占用率推荐上架棚番</div>
    </div>
  </div>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <section v-if="!auth.isViewer" class="card">
    <h2>新建入库单</h2>
    <div class="toolbar" style="margin:0">
      <input v-model="supplierName" placeholder="供应商名称" />
      <select v-model="skuCode">
        <option v-for="s in SKU_OPTIONS" :key="s.code" :value="s.code">{{ s.code }} {{ s.name }}</option>
      </select>
      <input v-model.number="qty" type="number" min="1" style="width:90px" />
      <button class="btn primary" :disabled="!supplierName || qty < 1"
        @click="act(() => wmsApi.createInbound({ supplierName, skuCode, qty }), '入库单已创建')">
        创建入库单</button>
    </div>
  </section>

  <section v-for="order in orders" :key="order.id" class="card">
    <div class="toolbar" style="margin-bottom:8px">
      <b>{{ order.orderNo }}</b>
      <span>{{ order.supplierName }}</span>
      <span class="tag" :class="order.status === 'DONE' ? 'ok' : order.status === 'RECEIVED' ? 'warn' : 'info'">
        {{ STATUS_LABEL[order.status] || order.status }}</span>
      <span class="hint">预计到货 {{ order.eta || '-' }}</span>
      <span class="spacer"></span>
      <template v-if="!auth.isViewer">
        <button v-if="order.status === 'PENDING'" class="btn primary" @click="receive(order)">确认收货（検品）</button>
        <button v-if="order.status === 'RECEIVED'" class="btn accent"
          @click="act(() => wmsApi.putawayInbound(order.id), `${order.orderNo} 已上架完成`)">
          按推荐上架（棚入れ）</button>
      </template>
    </div>
    <table>
      <thead><tr><th>商品</th><th>温区</th><th>计划</th><th>实收录入</th><th>已上架</th><th>批次/效期</th><th>上架推荐棚番</th></tr></thead>
      <tbody>
        <tr v-for="line in order.lines" :key="line.id">
          <td>{{ line.skuName }} <span class="hint">{{ line.skuCode }}</span></td>
          <td>{{ ZONE_SHORT[line.zone] }}</td>
          <td>{{ line.planQty }}</td>
          <td>
            <input v-if="order.status === 'PENDING' && !auth.isViewer" v-model.number="receiveQty[line.id]"
                   type="number" min="0" style="width:80px" />
            <span v-else>{{ line.receivedQty }}</span>
            <span v-if="order.status !== 'PENDING' && line.receivedQty !== line.planQty" class="tag warn">
              差异 {{ line.receivedQty - line.planQty }}</span>
          </td>
          <td>{{ line.putawayQty }}</td>
          <td>{{ line.batchNo || '-' }} / {{ line.expiryDate || '-' }}</td>
          <td>
            <template v-if="line.recommendedLocationCode">
              <b>{{ line.recommendedLocationCode }}</b>
              <div class="hint">{{ line.recommendReason }}</div>
            </template>
            <span v-else class="hint">收货后生成</span>
          </td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
