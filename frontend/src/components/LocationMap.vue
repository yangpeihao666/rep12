<script setup lang="ts">
// 库位地图（棚番マップ）：SVG 自绘三温区热力图。
// 横轴 bay（列位）、纵轴 aisle×level 展开；颜色=占用率热力，点击格子看详情。
import { computed } from 'vue'
import { heatColor, occupancy, ZONE_SHORT } from '../logic/wms'
import type { LocationItem, TempZone } from '../types'

const props = defineProps<{
  locations: LocationItem[]
  selectedCode?: string
}>()
const emit = defineEmits<{ (e: 'select', loc: LocationItem): void }>()

const ZONES: TempZone[] = ['AMBIENT', 'CHILLED', 'FROZEN']
const CELL = 26
const GAP = 3

interface Cell { loc: LocationItem; x: number; y: number }

// 每个温区一块：行 = aisle(1..4)×level(1..3) 共12行，列 = bay(1..8)
const blocks = computed(() =>
  ZONES.map((zone) => {
    const locs = props.locations.filter((l) => l.zone === zone)
    const cells: Cell[] = locs.map((loc) => ({
      loc,
      x: (loc.bay - 1) * (CELL + GAP),
      y: ((loc.aisle - 1) * 3 + (loc.level - 1)) * (CELL + GAP),
    }))
    const used = locs.filter((l) => l.usedQty > 0).length
    return {
      zone, cells, total: locs.length, used,
      utilization: locs.length ? Math.round((used / locs.length) * 100) : 0,
      width: 8 * (CELL + GAP), height: 12 * (CELL + GAP),
    }
  }).filter((b) => b.total > 0),
)
</script>

<template>
  <div class="map-wrap">
    <div v-for="block in blocks" :key="block.zone" class="map-block">
      <div class="map-head">
        <strong>{{ ZONE_SHORT[block.zone] }}区</strong>
        <span>{{ block.used }}/{{ block.total }} 库位占用 · {{ block.utilization }}%</span>
      </div>
      <svg :viewBox="`0 0 ${block.width} ${block.height}`" class="map-svg" role="img"
           :aria-label="`${ZONE_SHORT[block.zone]}区库位热力图`">
        <g v-for="cell in block.cells" :key="cell.loc.id">
          <rect
            :x="cell.x" :y="cell.y" :width="CELL" :height="CELL" rx="3"
            :fill="heatColor(cell.loc)"
            :stroke="cell.loc.code === selectedCode ? '#14532d' : '#ffffff'"
            :stroke-width="cell.loc.code === selectedCode ? 3 : 1"
            class="map-cell"
            @click="emit('select', cell.loc)"
          >
            <title>{{ cell.loc.code }} {{ cell.loc.skuName || '空位' }} 占用{{ occupancy(cell.loc) }}%</title>
          </rect>
          <text :x="cell.x + CELL / 2" :y="cell.y + CELL / 2 + 3" text-anchor="middle" class="map-text">
            {{ cell.loc.usedQty || '' }}
          </text>
        </g>
      </svg>
      <div class="map-axis">横：列位 bay 1-8 · 纵：通道 aisle×层 level（每通道3层）</div>
    </div>
    <div class="map-legend">
      <span><i style="background:#dcfce7"></i>空位</span>
      <span><i style="background:#86efac"></i>&lt;40%</span>
      <span><i style="background:#fde68a"></i>40-70%</span>
      <span><i style="background:#fdba74"></i>70-90%</span>
      <span><i style="background:#f87171"></i>≥90%</span>
      <span><i style="background:#64748b"></i>冻结</span>
    </div>
  </div>
</template>
