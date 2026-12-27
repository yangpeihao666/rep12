import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

// WMS 前端：开发端口 5179（订货5173/ERP5174/门户5175/MES5176/HR5177/TMS5178 顺延）。
// 后端 8087，/api 走 Vite 代理；VITE_PROXY_TARGET 可改代理目标。
// 后端不可用时 api 层自动降级演示数据（见 src/api/client.ts），页面标注「演示数据」。
export default defineConfig({
  plugins: [vue()],
  base: process.env.VITE_BASE || '/',
  server: {
    port: 5179,
    proxy: {
      '/api': { target: process.env.VITE_PROXY_TARGET || 'http://localhost:8087', changeOrigin: true },
    },
  },
  test: { environment: 'jsdom' },
})
