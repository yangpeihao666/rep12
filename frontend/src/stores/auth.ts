// 登录态 store：token/角色持久化到 localStorage，刷新不丢。
import { defineStore } from 'pinia'
import type { LoginResult, Role } from '../types'

interface AuthState {
  token: string
  username: string
  displayName: string
  role: Role | ''
}

function load(): AuthState {
  try {
    const raw = localStorage.getItem('wms-auth')
    if (raw) return JSON.parse(raw) as AuthState
  } catch { /* 忽略损坏的本地缓存 */ }
  return { token: '', username: '', displayName: '', role: '' }
}

export const useAuthStore = defineStore('auth', {
  state: (): AuthState => load(),
  getters: {
    isLoggedIn: (s) => !!s.token,
    isViewer: (s) => s.role === 'viewer',
    homePath: (s) => (s.role === 'operator' ? '/pda' : '/admin'),
  },
  actions: {
    setLogin(result: LoginResult) {
      this.token = result.token
      this.username = result.username
      this.displayName = result.displayName || result.username
      this.role = result.role
      localStorage.setItem('wms-auth', JSON.stringify({
        token: this.token, username: this.username,
        displayName: this.displayName, role: this.role,
      }))
    },
    logout() {
      this.token = ''; this.username = ''; this.displayName = ''; this.role = ''
      localStorage.removeItem('wms-auth')
    },
  },
})
