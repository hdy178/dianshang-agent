<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

const open = ref(false)
const launched = ref(false)
const ready = ref(false)
const frame = ref<HTMLIFrameElement | null>(null)

type AgentMessage = {
  type: 'mall:agent:navigate'
  path: string
}

const storefrontRoutes: Record<string, { path: string; tab: boolean }> = {
  cart: { path: '/pages/cart/cart', tab: true },
  home: { path: '/pages/index/index', tab: true },
  orders: { path: '/pages/order/order', tab: false },
}

const show = () => {
  launched.value = true
  open.value = true
  document.documentElement.classList.add('mall-agent-open')
}

const hide = () => {
  open.value = false
  document.documentElement.classList.remove('mall-agent-open')
}

const handleKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && open.value) hide()
}

const handleAgentMessage = (event: MessageEvent<AgentMessage>) => {
  if (event.origin !== window.location.origin || event.source !== frame.value?.contentWindow) return
  if (event.data?.type !== 'mall:agent:navigate') return
  const destination = storefrontRoutes[event.data.path]
  if (!destination) return
  hide()
  if (destination.tab) uni.switchTab({ url: destination.path })
  else uni.navigateTo({ url: destination.path })
}

onMounted(() => {
  window.addEventListener('mall:agent-open', show)
  window.addEventListener('message', handleAgentMessage)
  window.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  window.removeEventListener('mall:agent-open', show)
  window.removeEventListener('message', handleAgentMessage)
  window.removeEventListener('keydown', handleKeydown)
  document.documentElement.classList.remove('mall-agent-open')
})
</script>

<template>
  <button
    class="agent-launcher" data-testid="agent-launcher" role="button" tabindex="0"
    aria-label="打开 AI 导购" @click="show" @keydown.enter.prevent="show" @keydown.space.prevent="show"
  >
    <span class="launcher-mark">AI</span>
    <span>智能导购</span>
  </button>

  <div class="agent-backdrop" :class="{ visible: open }" @click="hide"></div>
  <aside class="agent-dock" :class="{ visible: open }" aria-label="Mall AI 智能导购" :aria-hidden="!open">
    <header class="dock-header">
      <div class="dock-title">
        <span class="dock-mark">AI</span>
        <div>
          <strong>Mall 智能导购</strong>
          <small>选品、对比、购物车与结算确认</small>
        </div>
      </div>
      <button
        class="dock-close" role="button" tabindex="0" aria-label="关闭 AI 导购"
        @click="hide" @keydown.enter.prevent="hide" @keydown.space.prevent="hide"
      >×</button>
    </header>
    <div v-if="launched && !ready" class="dock-loading">正在连接智能导购...</div>
    <iframe
      v-if="launched"
      ref="frame"
      class="agent-frame"
      src="/agent-ui/?embedded=1"
      title="Mall AI 智能导购"
      allow="clipboard-read; clipboard-write"
      @load="ready = true"
    ></iframe>
  </aside>
</template>

<style scoped>
.agent-launcher {
  position: fixed;
  right: 22px;
  bottom: 28px;
  z-index: 880;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 46px;
  padding: 0 16px 0 8px;
  border: 1px solid #e1251b;
  border-radius: 23px;
  background: #fff;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.16);
  color: #292b2f;
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
}
.launcher-mark,
.dock-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  background: #e1251b;
  color: #fff;
  font-weight: 800;
}
.launcher-mark { width: 30px; height: 30px; border-radius: 50%; font-size: 11px; }
.agent-backdrop {
  position: fixed;
  inset: 0;
  z-index: 900;
  visibility: hidden;
  background: rgba(18, 20, 24, 0.38);
  opacity: 0;
  transition: opacity 180ms ease, visibility 180ms ease;
}
.agent-backdrop.visible { visibility: visible; opacity: 1; }
.agent-dock {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: 910;
  display: grid;
  grid-template-rows: 64px minmax(0, 1fr);
  width: min(760px, calc(100vw - 80px));
  min-width: 560px;
  background: #f4f6f8;
  box-shadow: -12px 0 36px rgba(0, 0, 0, 0.18);
  transform: translateX(102%);
  transition: transform 220ms ease;
}
.agent-dock.visible { transform: translateX(0); }
.dock-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 18px;
  border-bottom: 1px solid #e3e5e8;
  background: #fff;
}
.dock-title { display: flex; align-items: center; gap: 11px; min-width: 0; }
.dock-mark { width: 34px; height: 34px; border-radius: 4px; font-size: 12px; }
.dock-title strong,
.dock-title small { display: block; }
.dock-title strong { color: #202226; font-size: 15px; }
.dock-title small { margin-top: 3px; color: #85888d; font-size: 11px; }
.dock-close {
  width: 36px;
  height: 36px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #55585d;
  font-size: 28px;
  line-height: 1;
  cursor: pointer;
}
.dock-close:hover { background: #f1f2f3; color: #e1251b; }
.agent-frame { width: 100%; height: 100%; border: 0; background: #f4f6f8; }
.dock-loading {
  position: absolute;
  inset: 64px 0 0;
  display: grid;
  place-items: center;
  color: #777b80;
  font-size: 13px;
}
:global(html.mall-agent-open),
:global(html.mall-agent-open body) { overflow: hidden; }
@media (max-width: 767px) {
  .agent-launcher { right: 14px; bottom: 68px; height: 42px; padding-right: 13px; font-size: 12px; }
  .agent-dock { width: 100vw; min-width: 0; }
  .dock-header { height: 58px; }
  .dock-title small { display: none; }
}
</style>
