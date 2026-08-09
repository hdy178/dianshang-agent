<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import AgentSidebar from '../components/navigation/AgentSidebar.vue'
import AgentTopbar from '../components/header/AgentTopbar.vue'
import ConversationHeader from '../components/conversation/ConversationHeader.vue'
import MessageComposer from '../components/conversation/MessageComposer.vue'
import MessageList from '../components/conversation/MessageList.vue'
import { resolveAgentRuntime } from '../config/runtime'
import { useConversationStore } from '../stores/conversation'

const props = defineProps<{ store?: ReturnType<typeof useConversationStore>, runtimeValue?: string }>()
const conversation = props.store ?? useConversationStore()
const width = ref(typeof window === 'undefined' ? 1440 : window.innerWidth)
const navigationOpen = ref(false)
const traceOpen = ref(false)
const navigationTrigger = ref<HTMLButtonElement | null>(null)
const traceTrigger = ref<HTMLButtonElement | null>(null)

const runtime = computed(() => resolveAgentRuntime(props.runtimeValue ?? import.meta.env.VITE_AGENT_RUNTIME))
const breakpoint = computed(() => width.value < 900 ? 'mobile' : width.value < 1280 ? 'tablet' : 'desktop')
const health = computed(() => conversation.busy ? 'streaming' : conversation.errorCode ? 'degraded' : 'ready')

function updateWidth() {
  width.value = window.innerWidth
  if (width.value >= 1280) traceOpen.value = false
  if (width.value >= 900) navigationOpen.value = false
}

async function createConversation() {
  await conversation.createConversation('新导购会话')
}

async function send(content: string) {
  if (conversation.busy) return
  if (conversation.activeConversationId === null) {
    const created = await conversation.createConversation(content.slice(0, 32))
    if (!created) return
  }
  await conversation.sendActive(content)
}

function stop() { conversation.abort() }

async function closeNavigation() {
  navigationOpen.value = false
  await nextTick()
  navigationTrigger.value?.focus()
}

async function closeTrace() {
  traceOpen.value = false
  await nextTick()
  traceTrigger.value?.focus()
}

onMounted(() => {
  window.addEventListener('resize', updateWidth)
  void conversation.loadConversations()
})
onBeforeUnmount(() => window.removeEventListener('resize', updateWidth))
</script>

<template>
  <div class="agent-workbench" :class="[`is-${breakpoint}`, { 'navigation-open': navigationOpen, 'trace-open': traceOpen }]">
    <div v-if="navigationOpen || traceOpen" class="drawer-scrim" @click="navigationOpen ? closeNavigation() : closeTrace()"></div>
    <aside data-testid="sidebar-shell" class="sidebar-shell" :class="{ 'is-open': navigationOpen }">
      <AgentSidebar
        :conversations="conversation.conversations" :active-conversation-id="conversation.activeConversationId"
        :status="conversation.listStatus" :creating="conversation.creating"
        @select="id => { void conversation.selectConversation(id); navigationOpen = false }"
        @create="createConversation" @close="closeNavigation"
      />
    </aside>
    <div class="workbench-main">
      <AgentTopbar
        :runtime="runtime" :health="health" :trace-id="conversation.traceId"
        @navigation="event => { navigationTrigger = event.currentTarget as HTMLButtonElement; navigationOpen = true }"
        @trace="event => { traceTrigger = event.currentTarget as HTMLButtonElement; traceOpen = true }"
      />
      <div class="workbench-content">
        <main class="conversation-pane">
          <ConversationHeader :title="conversation.activeConversationTitle" :loading="conversation.detailStatus === 'loading'" />
          <div v-if="conversation.detailStatus === 'error'" class="status-banner error detail-error" role="alert">会话详情加载失败，请重新选择会话。</div>
          <MessageList
            :messages="conversation.messages" :assistant-draft="conversation.assistantDraft" :busy="conversation.busy"
            :interrupted="conversation.interrupted" :error-code="conversation.errorCode"
          />
          <div v-if="conversation.lastFailedContent && !conversation.busy" class="retry-row">
            <button data-testid="retry-message" class="button button-secondary" type="button" @click="conversation.retryFailed()">重试上次消息</button>
          </div>
          <MessageComposer :busy="conversation.busy" @send="send" @stop="stop" />
        </main>
        <aside class="insight-rail" :class="{ 'is-open': traceOpen }" aria-label="执行详情占位">
          <div class="insight-header"><div><span class="eyebrow">执行详情</span><h2>洞察与操作</h2></div><button type="button" class="drawer-close" aria-label="关闭执行详情" @click="closeTrace">×</button></div>
          <div class="insight-empty"><span aria-hidden="true">◎</span><h3>等待 Agent 执行</h3><p>商品洞察、对比结果与可审计工具轨迹将在这里呈现。</p><small>不会展示模型思维链</small></div>
        </aside>
      </div>
    </div>
  </div>
</template>
