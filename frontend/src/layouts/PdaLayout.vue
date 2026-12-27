<script setup lang="ts">
// 作业员 PDA/H5 布局：大按钮、底部导航、扫码优先。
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
  <div class="pda-shell">
    <header class="pda-head">
      <span class="title">PDA 作业 <span class="jp" style="color:#86efac">作業端末</span></span>
      <DemoBadge />
      <span class="who">{{ auth.displayName }}
        <button class="btn" style="padding:4px 10px;margin-left:8px" @click="logout">退出</button>
      </span>
    </header>
    <main class="pda-body">
      <RouterView />
    </main>
    <nav class="pda-nav">
      <RouterLink to="/pda">任务列表</RouterLink>
      <RouterLink to="/pda/scan">扫码作业</RouterLink>
      <RouterLink to="/admin">管理端</RouterLink>
    </nav>
  </div>
</template>
