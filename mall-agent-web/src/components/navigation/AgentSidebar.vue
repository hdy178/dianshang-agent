<script setup lang="ts">
import type { ConversationSummary } from '../../api/agent-types'

defineProps<{
  conversations: ConversationSummary[]
  activeConversationId: number | null
  status: 'idle' | 'loading' | 'ready' | 'empty' | 'error'
  creating?: boolean
}>()
const emit = defineEmits<{ select: [id: number], create: [], close: [] }>()
</script>

<template>
  <nav class="agent-sidebar" aria-label="Mall Intelligence 导航">
    <div class="sidebar-brand"><span class="brand-mark">MI</span><span><strong>Mall Intelligence</strong><small>AI Commerce Agent</small></span></div>
    <button data-testid="close-navigation" class="mobile-close" type="button" aria-label="关闭导航" @click="emit('close')">×</button>
    <div class="scene-title">工作场景</div>
    <div class="scene-active"><span aria-hidden="true">✦</span><span><strong>智能导购</strong><small>检索 · 对比 · 决策</small></span></div>
    <div class="recent-header"><span>最近会话</span><button data-testid="create-conversation" type="button" :disabled="creating" aria-label="新建会话" @click="emit('create')">＋</button></div>
    <div class="conversation-nav" aria-live="polite">
      <p v-if="status === 'loading'">正在加载最近会话…</p>
      <div v-else-if="status === 'error'" class="nav-error">最近会话加载失败</div>
      <p v-else-if="status === 'empty' || (status === 'ready' && conversations.length === 0)">暂无会话</p>
      <button
        v-for="conversation in conversations" v-else :key="conversation.id"
        :data-testid="`conversation-${conversation.id}`" type="button"
        :class="{ active: conversation.id === activeConversationId }"
        :aria-current="conversation.id === activeConversationId ? 'page' : undefined"
        @click="emit('select', conversation.id)"
      ><strong>{{ conversation.title }}</strong><small>{{ new Date(conversation.lastActiveAt).toLocaleDateString('zh-CN') }}</small></button>
    </div>
    <div class="sidebar-bottom">
      <button data-testid="preferences-placeholder" type="button" disabled><span>偏好与记忆</span><small>即将开放</small></button>
      <span class="privacy-note">会员数据已隔离 · 全链路可审计</span>
    </div>
  </nav>
</template>
