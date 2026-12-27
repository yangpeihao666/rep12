<script setup lang="ts">
// 登录页：演示账号一键填充（admin/operator/viewer，口令 Wms@123456），
// 按角色跳转：operator → PDA 作业端，admin/viewer → 管理端。
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { wmsApi } from '../api/wms'
import DemoBadge from '../components/DemoBadge.vue'
import { useAuthStore } from '../stores/auth'
import type { Role } from '../types'

const router = useRouter()
const auth = useAuthStore()
const username = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)

const DEMO: Array<{ user: string; role: Role; label: string }> = [
  { user: 'admin', role: 'admin', label: '仓储主管' },
  { user: 'operator', role: 'operator', label: '作业员 PDA' },
  { user: 'viewer', role: 'viewer', label: '只读查看' },
]

function fill(user: string) {
  username.value = user
  password.value = 'Wms@123456'
  error.value = ''
}

async function login() {
  error.value = ''
  loading.value = true
  try {
    const result = await wmsApi.login(username.value.trim(), password.value)
    auth.setLogin(result)
    router.push(auth.homePath)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-wrap">
    <form class="login-card" @submit.prevent="login">
      <h1>仓储管理 WMS</h1>
      <p class="hint">入庫・出庫・棚卸・ピッキング・棚番管理 <DemoBadge /></p>
      <label for="username">账号</label>
      <input id="username" v-model="username" autocomplete="username" placeholder="admin / operator / viewer" />
      <label for="password">口令</label>
      <input id="password" v-model="password" type="password" autocomplete="current-password" placeholder="Wms@123456" />
      <p v-if="error" class="error">{{ error }}</p>
      <button class="btn primary big-btn" style="margin-top:18px" :disabled="loading || !username || !password">
        {{ loading ? '登录中…' : '登录' }}
      </button>
      <p class="hint" style="margin-top:16px">演示账号一键填充（口令统一 Wms@123456）：</p>
      <div class="demo-accounts">
        <button v-for="d in DEMO" :key="d.user" type="button" class="btn" @click="fill(d.user)">
          <b>{{ d.user }}</b>{{ d.label }}
        </button>
      </div>
    </form>
  </div>
</template>
