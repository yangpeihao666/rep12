<script setup lang="ts">
// 演示数据标注：后端不可用降级 mock 时全局可见，避免把演示数据当真实库存。
import { apiState } from '../api/client'
</script>

<template>
  <span v-if="apiState.demoMode" class="demo-badge" title="后端 8087 不可用，当前为前端演示数据，操作只影响内存">
    演示数据（后端未连接）
  </span>
</template>
