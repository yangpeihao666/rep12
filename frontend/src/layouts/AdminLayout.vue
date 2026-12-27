<script setup lang="ts">
// 仓储管理端布局：左侧导航（中文+日语术语），viewer 只读提示。
import { useRouter } from 'vue-router'
import DemoBadge from '../components/DemoBadge.vue'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()

function logout() {
  auth.logout()
  router.push('/login')
}
</script>

<template>
  <div class="admin-shell">
    <aside class="sidebar">
      <div class="logo">仓储 WMS<small>入庫・出庫・棚卸・棚番</small></div>
      <nav>
        <RouterLink to="/admin">总览看板</RouterLink>
        <RouterLink to="/admin/locations">库位地图 <span class="jp">棚番</span></RouterLink>
        <RouterLink to="/admin/inbound">入库管理 <span class="jp">入庫</span></RouterLink>
        <RouterLink to="/admin/waves">波次拣货 <span class="jp">ピッキング</span></RouterLink>
        <RouterLink to="/admin/tasks">作业任务</RouterLink>
        <RouterLink to="/admin/stocktakes">盘点 <span class="jp">棚卸</span></RouterLink>
        <RouterLink to="/admin/alerts">效期预警</RouterLink>
        <RouterLink to="/admin/performance">绩效</RouterLink>
        <RouterLink to="/pda">切换 PDA 作业端</RouterLink>
      </nav>
      <div class="side-foot">
        {{ auth.displayName }}（{{ auth.role }}）
        <span v-if="auth.isViewer">· 只读</span>
        <br />
        <button class="btn" @click="logout">退出登录</button>
      </div>
    </aside>
    <main class="main">
      <div class="toolbar"><DemoBadge /></div>
      <RouterView />
    </main>
  </div>
</template>
