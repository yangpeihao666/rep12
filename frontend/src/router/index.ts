// 路由：同一 SPA 双形态，/admin 管理端 + /pda 作业端；未登录跳登录页，
// operator 登录默认进 PDA，admin/viewer 进管理端（登录页按角色跳转）。
import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import PdaLayout from '../layouts/PdaLayout.vue'
import { useAuthStore } from '../stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/login' },
    { path: '/login', component: () => import('../views/LoginView.vue') },
    {
      path: '/admin',
      component: AdminLayout,
      children: [
        { path: '', component: () => import('../views/DashboardView.vue') },
        { path: 'locations', component: () => import('../views/LocationsView.vue') },
        { path: 'inbound', component: () => import('../views/InboundView.vue') },
        { path: 'waves', component: () => import('../views/WavesView.vue') },
        { path: 'tasks', component: () => import('../views/TasksView.vue') },
        { path: 'stocktakes', component: () => import('../views/StocktakesView.vue') },
        { path: 'alerts', component: () => import('../views/AlertsView.vue') },
        { path: 'performance', component: () => import('../views/PerformanceView.vue') },
      ],
    },
    {
      path: '/pda',
      component: PdaLayout,
      children: [
        { path: '', component: () => import('../views/PdaTasksView.vue') },
        { path: 'scan', component: () => import('../views/PdaScanView.vue') },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/login' },
  ],
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.path !== '/login' && !auth.isLoggedIn) return '/login'
  if (to.path === '/login' && auth.isLoggedIn) return auth.homePath
  return true
})

export default router
