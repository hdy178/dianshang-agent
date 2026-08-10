<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import AgentSidebar from '../components/navigation/AgentSidebar.vue'
import AgentTopbar from '../components/header/AgentTopbar.vue'
import ConversationHeader from '../components/conversation/ConversationHeader.vue'
import MessageComposer from '../components/conversation/MessageComposer.vue'
import MessageList from '../components/conversation/MessageList.vue'
import AgentTracePanel from '../components/trace/AgentTracePanel.vue'
import PendingCartAction from '../components/actions/PendingCartAction.vue'
import { resolveAgentRuntime } from '../config/runtime'
import { useConversationStore } from '../stores/conversation'

const props = defineProps<{ store?: ReturnType<typeof useConversationStore>, runtimeValue?: string }>()
const conversation = props.store ?? useConversationStore()
const width = ref(typeof window === 'undefined' ? 1440 : window.innerWidth)
const navigationOpen = ref(false)
const traceOpen = ref(false)
const navigationTrigger = ref<HTMLButtonElement | null>(null)
const traceTrigger = ref<HTMLButtonElement | null>(null)
const navigationDrawer = ref<HTMLElement | null>(null)
const traceDrawer = ref<HTMLElement | null>(null)

const runtime = computed(() => resolveAgentRuntime(
  props.runtimeValue ?? import.meta.env.VITE_AGENT_RUNTIME,
  import.meta.env.VITE_AGENT_MODEL_LABEL,
))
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

function recover() { void conversation.recoverInterrupted() }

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

function focusableElements(container: HTMLElement | null): HTMLElement[] {
  if (!container) return []
  return Array.from(container.querySelectorAll<HTMLElement>(
    'button:not([disabled]), [href], input:not([disabled]), textarea:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"])',
  ))
}

async function openNavigation(event: MouseEvent) {
  navigationTrigger.value = event.currentTarget as HTMLButtonElement
  navigationOpen.value = true
  await nextTick()
  focusableElements(navigationDrawer.value)[0]?.focus()
}

async function openTrace(event: MouseEvent) {
  traceTrigger.value = event.currentTarget as HTMLButtonElement
  traceOpen.value = true
  await nextTick()
  focusableElements(traceDrawer.value)[0]?.focus()
}

async function selectConversation(id: number) {
  const selection = conversation.selectConversation(id)
  if (navigationOpen.value) await closeNavigation()
  await selection
}

function closeActiveDrawer() {
  if (navigationOpen.value) void closeNavigation()
  else if (traceOpen.value) void closeTrace()
}

function trapFocus(event: KeyboardEvent, container: HTMLElement | null) {
  const focusable = focusableElements(container)
  if (focusable.length === 0) return
  const first = focusable[0]!
  const last = focusable.at(-1)!
  const active = document.activeElement
  if (focusable.length === 1 || (event.shiftKey && (active === first || !container?.contains(active))) || (!event.shiftKey && active === last)) {
    event.preventDefault()
    ;(event.shiftKey ? last : first).focus()
  }
}

function handleDrawerKeydown(event: KeyboardEvent) {
  if (!navigationOpen.value && !traceOpen.value) return
  if (event.key === 'Escape') {
    event.preventDefault()
    closeActiveDrawer()
    return
  }
  if (event.key !== 'Tab') return
  trapFocus(event, navigationOpen.value ? navigationDrawer.value : traceDrawer.value)
}

onMounted(() => {
  window.addEventListener('resize', updateWidth)
  void conversation.loadConversations()
})
onBeforeUnmount(() => window.removeEventListener('resize', updateWidth))
</script>

<template>
  <div class="agent-workbench" :class="[`is-${breakpoint}`, { 'navigation-open': navigationOpen, 'trace-open': traceOpen }]" @keydown="handleDrawerKeydown">
    <div v-if="navigationOpen || traceOpen" class="drawer-scrim" @click="closeActiveDrawer"></div>
    <aside
      ref="navigationDrawer" data-testid="sidebar-shell" class="sidebar-shell" :class="{ 'is-open': navigationOpen }"
      :role="breakpoint === 'mobile' && navigationOpen ? 'dialog' : undefined"
      :aria-modal="breakpoint === 'mobile' && navigationOpen ? 'true' : undefined"
      :aria-label="breakpoint === 'mobile' && navigationOpen ? '导航抽屉' : undefined"
    >
      <AgentSidebar
        :conversations="conversation.conversations" :active-conversation-id="conversation.activeConversationId"
        :status="conversation.listStatus" :creating="conversation.creating"
        @select="selectConversation"
        @create="createConversation" @close="closeNavigation"
      />
    </aside>
    <div class="workbench-main">
      <AgentTopbar
        :runtime="runtime" :health="health" :trace-id="conversation.traceId"
        @navigation="openNavigation"
        @trace="openTrace"
      />
      <div class="workbench-content">
        <main class="conversation-pane">
          <ConversationHeader :title="conversation.activeConversationTitle" :loading="conversation.detailStatus === 'loading'" />
          <div v-if="conversation.detailStatus === 'error'" class="status-banner error detail-error" role="alert">会话详情加载失败，请重新选择会话。</div>
          <div v-if="conversation.errorCode && !conversation.busy" class="status-banner error detail-error" role="alert">
            当前操作未完成：{{ conversation.errorCode }}。请重试。
          </div>
          <MessageList
            :messages="conversation.messages" :assistant-draft="conversation.assistantDraft" :busy="conversation.busy"
            :interrupted="conversation.interrupted" :error-code="conversation.errorCode"
            :products="conversation.products" :comparison="conversation.comparison"
          />
          <div v-if="conversation.interrupted && conversation.activeMessageId !== null && !conversation.recoveryAttempted" class="retry-row recovery-row">
            <button data-testid="recover-response" class="button button-secondary" type="button" :disabled="conversation.recovering" @click="recover">
              {{ conversation.recovering ? '正在恢复…' : '恢复响应' }}
            </button>
          </div>
          <div v-if="conversation.lastFailedContent && !conversation.busy" class="retry-row">
            <button data-testid="retry-message" class="button button-secondary" type="button" @click="conversation.retryFailed()">重试上次消息</button>
          </div>
          <MessageComposer :busy="conversation.busy" @send="send" @stop="stop" />
        </main>
        <aside
          ref="traceDrawer" class="insight-rail" :class="{ 'is-open': traceOpen }" aria-label="Agent 执行详情"
          :role="breakpoint !== 'desktop' && traceOpen ? 'dialog' : undefined"
          :aria-modal="breakpoint !== 'desktop' && traceOpen ? 'true' : undefined"
        >
          <AgentTracePanel
            :runs="Object.values(conversation.toolRuns)" :usage="conversation.usage"
            :closable="breakpoint !== 'desktop'" @close="closeTrace"
          />
          <PendingCartAction
            v-if="conversation.pendingAction" :key="conversation.pendingAction.pendingActionId"
            :action="conversation.pendingAction"
            :confirm="conversation.confirmPendingAction"
            :cancel="conversation.cancelPendingAction"
          />
        </aside>
      </div>
    </div>
  </div>
</template>
