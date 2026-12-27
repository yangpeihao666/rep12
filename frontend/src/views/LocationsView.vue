<script setup lang="ts">
// 库位管理（棚番）：筛选 + SVG 热力地图点击详情 + 冻结/解冻/移库/补货。
import { computed, onMounted, ref } from 'vue'
import { wmsApi } from '../api/wms'
import LocationMap from '../components/LocationMap.vue'
import { occupancy, STATUS_LABEL, ZONE_LABEL } from '../logic/wms'
import { useAuthStore } from '../stores/auth'
import type { LocationItem } from '../types'

const auth = useAuthStore()
const locations = ref<LocationItem[]>([])
const zone = ref('')
const status = ref('')
const keyword = ref('')
const selected = ref<LocationItem | null>(null)
const message = ref('')
const error = ref('')
const moveTo = ref('')
const moveQty = ref(10)
const replenishQty = ref(20)

const filtered = computed(() => {
  let list = locations.value
  if (zone.value) list = list.filter((l) => l.zone === zone.value)
  if (status.value) list = list.filter((l) => l.status === status.value)
  if (keyword.value) {
    const k = keyword.value.toUpperCase()
    list = list.filter((l) => l.code.includes(k) || (l.skuCode || '').includes(k) || (l.skuName || '').includes(keyword.value))
  }
  return list
})

async function load() {
  error.value = ''
  try {
    const map = await wmsApi.locationMap()
    locations.value = map.zones.flatMap((z) => z.locations)
    if (selected.value) {
      selected.value = locations.value.find((l) => l.code === selected.value!.code) || null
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

onMounted(load)
</script>

<template>
  <div class="page-head">
    <div>
      <h1>库位地图 <span class="jp">棚番マップ</span></h1>
      <div class="sub">三温区热力图：颜色越红占用越高，点击格子查看棚番详情</div>
    </div>
  </div>

  <div class="toolbar">
    <select v-model="zone">
      <option value="">全部温区</option>
      <option value="AMBIENT">常温区</option>
      <option value="CHILLED">冷藏区（冷蔵）</option>
      <option value="FROZEN">冷冻区（冷凍）</option>
    </select>
    <select v-model="status">
      <option value="">全部状态</option>
      <option value="EMPTY">空位</option>
      <option value="OCCUPIED">占用</option>
      <option value="FULL">满位</option>
      <option value="FROZEN">冻结</option>
    </select>
    <input v-model="keyword" placeholder="搜索棚番 / SKU / 品名" />
    <span class="hint">筛选后 {{ filtered.length }} 个库位</span>
  </div>
  <p v-if="message" class="ok-msg">{{ message }}</p>
  <p v-if="error" class="error">{{ error }}</p>

  <div class="grid cols-2">
    <section class="card">
      <LocationMap :locations="filtered" :selected-code="selected?.code" @select="selected = $event" />
    </section>

    <section class="card">
      <h2>棚番详情</h2>
      <template v-if="selected">
        <table>
          <tbody>
            <tr><th>棚番</th><td><b style="font-size:18px">{{ selected.code }}</b>
              <span class="tag" :class="selected.status === 'FROZEN' ? 'frozen' : selected.status === 'EMPTY' ? 'ok' : 'info'">
                {{ STATUS_LABEL[selected.status] || selected.status }}</span></td></tr>
            <tr><th>温区</th><td>{{ ZONE_LABEL[selected.zone] }} · 通道{{ selected.aisle }} 列{{ selected.bay }} 层{{ selected.level }}</td></tr>
            <tr><th>商品</th><td>{{ selected.skuName || '（空位）' }} <span class="hint">{{ selected.skuCode || '' }}</span></td></tr>
            <tr><th>库存</th><td>{{ selected.usedQty }} / {{ selected.capacity }}（占用 {{ occupancy(selected) }}%）</td></tr>
            <tr><th>批次/效期</th><td>{{ selected.batchNo || '-' }} / {{ selected.expiryDate || '-' }}</td></tr>
          </tbody>
        </table>

        <div v-if="!auth.isViewer" style="margin-top:16px;display:grid;gap:14px">
          <div class="toolbar" style="margin:0">
            <button v-if="selected.status !== 'FROZEN'" class="btn danger"
              @click="act(() => wmsApi.freezeInventory({ locationCode: selected!.code }), `已冻结 ${selected.code}`)">
              冻结库位</button>
            <button v-else class="btn primary"
              @click="act(() => wmsApi.unfreezeInventory({ locationCode: selected!.code }), `已解冻 ${selected.code}`)">
              解冻库位</button>
          </div>
          <div class="toolbar" style="margin:0">
            <input v-model="moveTo" placeholder="目标棚番 如 A-01-01-1" style="width:170px" />
            <input v-model.number="moveQty" type="number" min="1" style="width:80px" />
            <button class="btn" :disabled="!moveTo || selected.usedQty === 0"
              @click="act(() => wmsApi.moveInventory({ fromLocationCode: selected!.code, toLocationCode: moveTo, qty: moveQty }), `已移库 ${moveQty} 件到 ${moveTo.toUpperCase()}`)">
              移库（移動）</button>
          </div>
          <div class="toolbar" style="margin:0">
            <input v-model.number="replenishQty" type="number" min="1" style="width:80px" />
            <button class="btn" :disabled="!selected.skuCode"
              @click="act(() => wmsApi.replenishInventory({ locationCode: selected!.code, qty: replenishQty }), `已补货 ${replenishQty} 件`)">
              补货（補充）</button>
          </div>
        </div>
        <p v-else class="hint">viewer 只读账号，不可冻结/移库/补货</p>
      </template>
      <p v-else class="hint">点击左侧地图任意格子查看详情</p>
    </section>
  </div>

  <section class="card">
    <h2>库位列表（筛选结果前 50 条）</h2>
    <table>
      <thead><tr><th>棚番</th><th>温区</th><th>状态</th><th>商品</th><th>库存/容量</th><th>占用</th><th>效期</th></tr></thead>
      <tbody>
        <tr v-for="l in filtered.slice(0, 50)" :key="l.id" class="clickable"
            :class="{ selected: l.code === selected?.code }" @click="selected = l">
          <td><b>{{ l.code }}</b></td>
          <td>{{ ZONE_LABEL[l.zone] }}</td>
          <td>{{ STATUS_LABEL[l.status] || l.status }}</td>
          <td>{{ l.skuName || '-' }} <span class="hint">{{ l.skuCode || '' }}</span></td>
          <td>{{ l.usedQty }}/{{ l.capacity }}</td>
          <td>{{ occupancy(l) }}%</td>
          <td>{{ l.expiryDate || '-' }}</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
