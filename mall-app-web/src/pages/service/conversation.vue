<template>
  <view class="service-page">
    <view class="service-header">
      <view><text class="eyebrow">店铺人工客服</text><text class="title">客服接待工作台</text></view>
      <view class="connection"><text class="dot"></text>实时服务就绪</view>
    </view>
    <view class="service-workspace">
      <aside class="queue-panel">
        <view class="panel-heading"><text>待接待队列</text><small>{{ queue.length }} 个会话</small></view>
        <scroll-view scroll-y class="queue-list">
          <button v-for="item in queue" :key="item.id" :class="{ active: selected?.id === item.id }" @click="selectConversation(item)">
            <view class="queue-top"><strong>{{ item.subject }}</strong><text>P{{ item.priority }}</text></view>
            <text class="shop-name" data-testid="assigned-shop">{{ item.shopName }}</text>
            <text class="queue-summary">{{ item.agentSummary || `${item.sourceType} #${item.sourceId || '-'}` }}</text>
            <view class="queue-meta"><text>{{ item.channel }}</text><text>{{ item.status }}</text></view>
          </button>
          <view v-if="!queue.length" class="queue-empty">当前没有待处理会话</view>
        </scroll-view>
      </aside>

      <main class="chat-panel">
        <template v-if="selected">
          <header class="chat-header">
            <view><strong>{{ selected.subject }}</strong><small>{{ selected.shopName }} · {{ selected.sourceType }} #{{ selected.sourceId }}</small></view>
            <view class="chat-actions">
              <button v-if="selected.status === 'QUEUED'" @click="acceptConversation">接入会话</button>
              <button class="secondary" @click="closeConversation">结束会话</button>
            </view>
          </header>
          <scroll-view scroll-y class="message-list" :scroll-into-view="lastMessageId">
            <view v-if="selected.agentSummary" class="agent-summary"><text>AI 导购摘要</text><p>{{ selected.agentSummary }}</p></view>
            <view v-for="message in messages" :id="`message-${message.id}`" :key="message.id" class="message" :class="message.senderType.toLowerCase()">
              <text class="sender">{{ message.senderType === 'MEMBER' ? '顾客' : '客服' }}</text>
              <p>{{ message.content }}</p><time>{{ message.createdAt }}</time>
            </view>
            <view v-if="!messages.length" class="message-empty">接入后即可开始沟通</view>
          </scroll-view>
          <footer class="composer">
            <textarea v-model="draft" :maxlength="4000" placeholder="输入回复内容" :disabled="selected.status === 'CLOSED'" @confirm="sendMessage" />
            <button :disabled="!draft.trim() || sending || selected.status === 'CLOSED'" @click="sendMessage">{{ sending ? '发送中' : '发送' }}</button>
          </footer>
        </template>
        <view v-else class="chat-empty"><text class="empty-mark">客</text><strong>选择一个会话开始接待</strong><small>每个会话只会路由到商品或订单所属店铺</small></view>
      </main>

      <aside class="context-panel">
        <view class="panel-heading"><text>会话上下文</text></view>
        <template v-if="selected">
          <dl>
            <div><dt>店铺</dt><dd>{{ selected.shopName }}</dd></div>
            <div><dt>会员</dt><dd>#{{ selected.memberId }}</dd></div>
            <div><dt>来源</dt><dd>{{ selected.sourceType }}</dd></div>
            <div><dt>业务 ID</dt><dd>{{ selected.sourceId || '-' }}</dd></div>
            <div><dt>渠道</dt><dd>{{ selected.channel }}</dd></div>
            <div><dt>状态</dt><dd>{{ selected.status }}</dd></div>
          </dl>
          <view class="boundary-note"><strong>店铺隔离已启用</strong><text>当前客服只能读取和处理所属店铺的会话、商品及订单上下文。</text></view>
        </template>
      </aside>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import {
  acceptServiceConversationAPI, closeServiceConversationAPI, getServiceMessagesAPI,
  getServiceQueueAPI, sendServiceMessageAPI,
  type ServiceConversation, type ServiceMessage,
} from '@/apis/customerService'

const shopId = ref(0)
const queue = ref<ServiceConversation[]>([])
const selected = ref<ServiceConversation | null>(null)
const messages = ref<ServiceMessage[]>([])
const draft = ref('')
const sending = ref(false)
const lastMessageId = computed(() => messages.value.length ? `message-${messages.value.at(-1)?.id}` : '')

async function loadQueue() {
  if (!shopId.value) return
  try {
    const result = await getServiceQueueAPI(shopId.value)
    queue.value = result.data
    if (selected.value) selected.value = queue.value.find(item => item.id === selected.value?.id) || selected.value
    if (!selected.value && queue.value[0]) await selectConversation(queue.value[0])
  } catch {
    queue.value = []
  }
}

async function selectConversation(conversation: ServiceConversation) {
  selected.value = conversation
  const result = await getServiceMessagesAPI(conversation.id)
  messages.value = result.data
}

async function acceptConversation() {
  if (!selected.value) return
  const result = await acceptServiceConversationAPI(selected.value.id)
  selected.value = result.data
  queue.value = queue.value.map(item => item.id === result.data.id ? result.data : item)
}

async function sendMessage() {
  const content = draft.value.trim()
  if (!selected.value || !content || sending.value) return
  sending.value = true
  try {
    const result = await sendServiceMessageAPI(selected.value.id, content)
    messages.value.push(result.data)
    draft.value = ''
  } finally {
    sending.value = false
  }
}

function closeConversation() {
  if (!selected.value || selected.value.status === 'CLOSED') return
  uni.showModal({
    title: '结束会话', content: '确认本次咨询已经处理完成？',
    success: async result => {
      if (!result.confirm || !selected.value) return
      const response = await closeServiceConversationAPI(selected.value.id, '客服工作台确认完成')
      selected.value = response.data
      queue.value = queue.value.filter(item => item.id !== response.data.id)
    },
  })
}

onLoad(options => {
  shopId.value = Number(options?.shopId || 0)
  void loadQueue()
})
</script>

<style scoped lang="scss">
.service-page { min-height: 100vh; padding: 22px max(20px, calc((100vw - 1280px) / 2)) 50px; color: #25272b; background: #f4f5f7; }
.service-header { display: flex; align-items: flex-end; justify-content: space-between; margin-bottom: 16px; }.eyebrow, .title { display: block; }.eyebrow { color: #e1251b; font-size: 12px; font-weight: 700; }.title { margin-top: 5px; font-size: 26px; font-weight: 800; }.connection { display: flex; align-items: center; gap: 7px; color: #36724e; font-size: 12px; }.dot { width: 8px; height: 8px; border-radius: 50%; background: #42a66b; }
.service-workspace { display: grid; grid-template-columns: 290px minmax(420px, 1fr) 240px; height: calc(100vh - 230px); min-height: 580px; border: 1px solid #dfe1e4; background: #fff; }
.queue-panel, .context-panel { min-width: 0; background: #fafafa; }.queue-panel { border-right: 1px solid #e5e6e8; }.context-panel { border-left: 1px solid #e5e6e8; }.panel-heading { display: flex; align-items: center; justify-content: space-between; height: 54px; padding: 0 16px; border-bottom: 1px solid #e5e6e8; }.panel-heading text { font-size: 14px; font-weight: 700; }.panel-heading small { color: #999; }
.queue-list { height: calc(100% - 54px); }.queue-list button { display: block; width: 100%; min-height: 122px; padding: 14px 16px; border: 0; border-bottom: 1px solid #e9eaec; border-radius: 0; background: transparent; text-align: left; }.queue-list button.active { background: #fff; box-shadow: inset 3px 0 #e1251b; }.queue-top, .queue-meta { display: flex; align-items: center; justify-content: space-between; }.queue-top strong { overflow: hidden; max-width: 210px; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }.queue-top > text { color: #e1251b; font-size: 10px; }.shop-name, .queue-summary { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }.shop-name { margin-top: 8px; color: #555; font-size: 12px; }.queue-summary { margin-top: 5px; color: #999; font-size: 11px; }.queue-meta { margin-top: 11px; color: #777; font-size: 10px; }.queue-empty { padding: 100px 20px; color: #aaa; text-align: center; font-size: 12px; }
.chat-panel { display: grid; grid-template-rows: 64px minmax(0, 1fr) 92px; min-width: 0; }.chat-header { display: flex; align-items: center; justify-content: space-between; padding: 0 18px; border-bottom: 1px solid #e5e6e8; }.chat-header strong, .chat-header small { display: block; }.chat-header strong { font-size: 14px; }.chat-header small { margin-top: 4px; color: #999; font-size: 10px; }.chat-actions { display: flex; gap: 8px; }.chat-actions button { height: 32px; padding: 0 12px; border: 1px solid #e1251b; border-radius: 2px; color: #fff; background: #e1251b; font-size: 11px; }.chat-actions button.secondary { color: #666; border-color: #ccc; background: #fff; }
.message-list { min-height: 0; padding: 18px; background: #f7f8fa; }.agent-summary { margin-bottom: 18px; padding: 12px 14px; border-left: 3px solid #e1251b; background: #fff; }.agent-summary text { color: #e1251b; font-size: 10px; font-weight: 700; }.agent-summary p { margin: 6px 0 0; color: #666; font-size: 12px; line-height: 1.6; }.message { max-width: 74%; margin: 0 0 16px; }.message.service, .message.staff { margin-left: auto; text-align: right; }.sender { display: block; margin-bottom: 5px; color: #888; font-size: 10px; }.message p { display: inline-block; margin: 0; padding: 10px 13px; border: 1px solid #e2e3e5; background: #fff; text-align: left; font-size: 12px; line-height: 1.6; }.message.service p, .message.staff p { color: #fff; border-color: #d61d15; background: #e1251b; }.message time { display: block; margin-top: 4px; color: #aaa; font-size: 9px; }.message-empty { padding: 140px 0; color: #aaa; text-align: center; font-size: 12px; }
.composer { display: grid; grid-template-columns: minmax(0, 1fr) 86px; gap: 10px; padding: 12px 14px; border-top: 1px solid #e5e6e8; }.composer textarea { width: 100%; height: 66px; padding: 8px 10px; border: 1px solid #ddd; font-size: 12px; }.composer button { height: 66px; border: 0; border-radius: 2px; color: #fff; background: #e1251b; font-weight: 700; }.composer button[disabled] { background: #ccc; }
.chat-empty { grid-row: 1 / -1; display: grid; place-items: center; align-content: center; gap: 10px; color: #777; }.empty-mark { display: grid; place-items: center; width: 52px; height: 52px; border: 1px solid #e1251b; color: #e1251b; font-size: 20px; }.chat-empty small { color: #aaa; }
.context-panel dl { margin: 0; padding: 8px 16px; }.context-panel dl div { display: flex; justify-content: space-between; gap: 12px; padding: 12px 0; border-bottom: 1px solid #e8e9eb; font-size: 11px; }.context-panel dt { color: #999; }.context-panel dd { margin: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; text-align: right; }.boundary-note { margin: 14px; padding: 12px; border: 1px solid #dce9e1; background: #f3f8f5; }.boundary-note strong, .boundary-note text { display: block; }.boundary-note strong { color: #36724e; font-size: 11px; }.boundary-note text { margin-top: 6px; color: #678071; font-size: 10px; line-height: 1.6; }
@media (max-width: 1050px) { .service-workspace { grid-template-columns: 260px minmax(380px, 1fr); }.context-panel { display: none; } }
@media (max-width: 760px) { .service-page { padding: 12px; }.service-workspace { grid-template-columns: 1fr; height: auto; min-height: calc(100vh - 100px); }.queue-panel { max-height: 260px; }.chat-panel { min-height: 560px; }.service-header { display: none; } }
</style>
