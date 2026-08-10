<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import type { ProductCard, ProductComparison as ProductComparisonDto } from '../../api/agent-types'
import type { ConversationMessage } from '../../stores/conversation'
import ProductCardGrid from '../artifacts/ProductCardGrid.vue'
import ProductComparison from '../artifacts/ProductComparison.vue'
import { formatAgentContent } from './format-agent-content'

const props = withDefaults(defineProps<{
  messages: ConversationMessage[], assistantDraft: string, busy: boolean,
  interrupted?: boolean, errorCode?: string | null,
  products?: ProductCard[], comparison?: ProductComparisonDto | null,
}>(), { interrupted: false, errorCode: null, products: () => [], comparison: null })

const viewport = ref<HTMLElement | null>(null)
const nearBottom = ref(true)
const hasNewBelow = ref(false)

function formatted(content: string) {
  return formatAgentContent(content)
}

const safeErrorGuidance = computed(() => {
  const code = props.errorCode
  if (code === 'RECOVERY_RESTART_REQUIRED') return '无法恢复本次响应，请重新发送请求。'
  if (code === 'RECOVERY_RATE_LIMITED') return '恢复请求过于频繁，请稍后重试。'
  if (code === 'RATE_LIMITED') return '请求过于频繁，请稍后重试。'
  if (code?.startsWith('RECOVERY_')) return '响应恢复失败，请重新发送请求。'
  if (code && (/^SSE_/u.test(code) || /(PROTOCOL|EVENT|FRAME|CONTENT_TYPE|UTF8|BUFFER|JSON|REST_RESPONSE)/u.test(code))) {
    return '响应数据异常，请重新发送请求。'
  }
  if (code === 'NETWORK_ERROR') return '消息发送失败，请检查网络后重试。'
  return '消息发送失败，请稍后重试。'
})

function measure() {
  const element = viewport.value
  if (!element) return
  nearBottom.value = element.scrollHeight - element.scrollTop - element.clientHeight <= 80
  if (nearBottom.value) hasNewBelow.value = false
}

function toLatest() {
  const element = viewport.value
  if (!element) return
  element.scrollTop = element.scrollHeight
  nearBottom.value = true
  hasNewBelow.value = false
}

watch(() => [props.messages.length, props.assistantDraft], async () => {
  const shouldFollow = nearBottom.value
  if (!shouldFollow) hasNewBelow.value = true
  await nextTick()
  if (shouldFollow) toLatest()
})
</script>

<template>
  <section class="message-region" aria-label="会话消息">
    <div ref="viewport" class="message-scroll" data-testid="message-scroll" @scroll="measure">
      <div v-if="messages.length === 0 && !assistantDraft" class="conversation-empty">
        <span class="empty-icon" aria-hidden="true">✦</span>
        <h2>开始一次可审计的智能导购</h2>
        <p>描述预算、用途与偏好。我会基于商城实时数据检索和比较，涉及购物车操作时始终由你确认。</p>
      </div>
      <article v-for="message in messages" :key="message.id" class="message" :class="`message-${message.role.toLowerCase()}`" :data-role="message.role">
        <div class="message-author">{{ message.role === 'USER' ? '你' : 'Mall Intelligence' }}</div>
        <template v-if="message.role === 'ASSISTANT' && !products.length && formatted(message.content).table.length">
          <div class="message-content">
            <p v-for="paragraph in formatted(message.content).intro" :key="paragraph" class="message-paragraph">{{ paragraph }}</p>
            <div class="agent-inline-products" data-testid="inline-product-list">
              <article v-for="(row, index) in formatted(message.content).table" :key="`${row.name}-${index}`" class="agent-inline-product">
                <div class="agent-inline-product-index">{{ String(index + 1).padStart(2, '0') }}</div>
                <div class="agent-inline-product-main">
                  <h3>{{ row.name }}</h3>
                  <p v-if="row.detail" class="agent-inline-product-detail">{{ row.detail }}</p>
                  <div class="agent-inline-product-meta">
                    <strong>{{ row.price || '价格待确认' }}</strong>
                    <span>{{ row.stock || '库存待确认' }}</span>
                  </div>
                </div>
              </article>
            </div>
            <p v-for="paragraph in formatted(message.content).outro" :key="paragraph" class="message-paragraph">{{ paragraph }}</p>
          </div>
        </template>
        <p v-else>{{ message.content }}</p>
      </article>
      <article v-if="assistantDraft && (busy || interrupted || errorCode)" class="message message-assistant is-streaming" aria-live="polite" aria-atomic="false">
        <div class="message-author">Mall Intelligence <span v-if="busy" class="stream-dot">生成中</span></div>
        <template v-if="!products.length && formatted(assistantDraft).table.length">
          <div class="message-content">
            <p v-for="paragraph in formatted(assistantDraft).intro" :key="paragraph" class="message-paragraph">{{ paragraph }}</p>
            <div class="agent-inline-products">
              <article v-for="(row, index) in formatted(assistantDraft).table" :key="`${row.name}-${index}`" class="agent-inline-product">
                <div class="agent-inline-product-index">{{ String(index + 1).padStart(2, '0') }}</div>
                <div class="agent-inline-product-main">
                  <h3>{{ row.name }}</h3>
                  <p v-if="row.detail" class="agent-inline-product-detail">{{ row.detail }}</p>
                  <div class="agent-inline-product-meta">
                    <strong>{{ row.price || '价格待确认' }}</strong>
                    <span>{{ row.stock || '库存待确认' }}</span>
                  </div>
                </div>
              </article>
            </div>
            <p v-for="paragraph in formatted(assistantDraft).outro" :key="paragraph" class="message-paragraph">{{ paragraph }}</p>
          </div>
        </template>
        <p v-else>{{ assistantDraft }}</p>
      </article>
      <div v-if="products.length || comparison" class="conversation-artifacts" aria-label="结构化商品结果">
        <ProductCardGrid v-if="products.length" :products="products" />
        <ProductComparison v-if="comparison" :comparison="comparison" />
      </div>
      <div v-if="interrupted" class="status-banner warning" role="status">本次生成已停止，已保留现有内容。</div>
      <div v-if="errorCode" class="status-banner error" role="alert">{{ safeErrorGuidance }}</div>
    </div>
    <button v-if="hasNewBelow" data-testid="return-latest" class="return-latest" type="button" @click="toLatest">回到最新</button>
  </section>
</template>
