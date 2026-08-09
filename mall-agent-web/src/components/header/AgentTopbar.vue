<script setup lang="ts">
import type { AgentRuntimeDisplay } from '../../config/runtime'

defineProps<{ runtime: AgentRuntimeDisplay, health: 'ready' | 'streaming' | 'degraded', traceId: string | null }>()
const emit = defineEmits<{ navigation: [event: MouseEvent], trace: [event: MouseEvent] }>()
</script>

<template>
  <header class="agent-topbar">
    <button data-testid="toggle-navigation" class="topbar-icon nav-trigger" type="button" aria-label="打开导航" @click="emit('navigation', $event)">☰</button>
    <div class="topbar-title"><strong>智能导购工作台</strong><small>基于商城实时数据的选购与决策支持</small></div>
    <div class="topbar-status">
      <span class="runtime-badge" :class="{ warning: runtime.warning }" :title="runtime.warning ? 'VITE_AGENT_RUNTIME 配置无效' : '构建时运行模式'">{{ runtime.label }}</span>
      <span class="health" :class="health"><i></i>{{ health === 'ready' ? '服务正常' : health === 'streaming' ? '正在流式响应' : '服务异常' }}</span>
      <span class="trace-id">审计编号 <code>{{ traceId || '待生成' }}</code></span>
      <button data-testid="toggle-trace" class="topbar-icon trace-trigger" type="button" aria-label="打开执行详情" @click="emit('trace', $event)">☷</button>
    </div>
  </header>
</template>
