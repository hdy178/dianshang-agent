<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { ActionConfirmation, PendingCartAction } from '../../api/agent-types'

const props = defineProps<{
  action: PendingCartAction
  confirm: (actionId: number) => Promise<ActionConfirmation>
  cancel: (actionId: number) => Promise<void>
}>()

type Outcome = { kind: 'success' | 'cancelled' | 'error', message: string, traceId: string | null, cartItemId: number | null }
type PresentationState = 'pending' | 'success' | 'cancelled' | 'expired'
const busy = ref(false)
const outcome = ref<Outcome | null>(null)
const result = ref<HTMLElement | null>(null)
const expired = computed(() => Date.parse(props.action.expiresAt) <= Date.now())
const displayName = computed(() => props.action.displayName?.trim() || `商品 ${props.action.productId}`)
const presentationState = computed<PresentationState>(() => {
  if (outcome.value?.kind === 'success') return 'success'
  if (outcome.value?.kind === 'cancelled') return 'cancelled'
  return expired.value ? 'expired' : 'pending'
})
const boundaryLabel = computed(() => ({
  pending: '需要你的明确确认', success: '已完成', cancelled: '已取消', expired: '已过期',
})[presentationState.value])
const statusLabel = computed(() => ({
  pending: '待确认', success: '已完成', cancelled: '已取消', expired: '已过期',
})[presentationState.value])

function formatExpiry(value: string) {
  const parts = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
  }).formatToParts(new Date(value))
  const byType = Object.fromEntries(parts.map(part => [part.type, part.value]))
  return `${byType.year}/${byType.month}/${byType.day} ${byType.hour}:${byType.minute}:${byType.second}`
}

function safeFailure(failure: unknown): Pick<Outcome, 'message' | 'traceId'> {
  const error = failure as { code?: string, status?: number, traceId?: string | null }
  let message = '操作暂时无法完成，请稍后重试'
  if (error.status === 429 || error.code === 'RATE_LIMITED') message = '操作过于频繁，请稍后重试'
  else if (error.code?.includes('EXPIRED')) message = '确认已过期，请重新发起请求'
  else if (error.status === 404 || error.status === 401 || error.code?.includes('HIDDEN')) message = '无法访问该操作，请重新发起请求'
  else if (error.status === 409 || error.code?.includes('CONFLICT')) message = '操作状态已变化，请刷新会话后重试'
  else if (error.code === 'NETWORK_ERROR') message = '网络连接异常，请检查网络后重试'
  return { message, traceId: typeof error.traceId === 'string' ? error.traceId : null }
}

async function focusOutcome() {
  await nextTick()
  result.value?.focus()
}

async function confirmAction() {
  if (busy.value || (outcome.value && outcome.value.kind !== 'error') || expired.value) return
  outcome.value = null
  busy.value = true
  try {
    const receipt = await props.confirm(props.action.pendingActionId)
    outcome.value = {
      kind: 'success',
      message: receipt.replayed || receipt.quantity === 0 ? '该操作已完成' : '已加入购物车',
      traceId: null,
      cartItemId: receipt.cartItemId ?? null,
    }
  } catch (failure) {
    outcome.value = { kind: 'error', ...safeFailure(failure), cartItemId: null }
  } finally {
    busy.value = false
    await focusOutcome()
  }
}

async function cancelAction() {
  if (busy.value || (outcome.value && outcome.value.kind !== 'error') || expired.value) return
  outcome.value = null
  busy.value = true
  try {
    await props.cancel(props.action.pendingActionId)
    outcome.value = { kind: 'cancelled', message: '操作已取消', traceId: null, cartItemId: null }
  } catch (failure) {
    outcome.value = { kind: 'error', ...safeFailure(failure), cartItemId: null }
  } finally {
    busy.value = false
    await focusOutcome()
  }
}
</script>

<template>
  <section
    class="pending-cart-action" :class="`is-${presentationState}`" data-testid="pending-cart-action"
    aria-labelledby="pending-cart-title"
  >
    <div class="action-boundary-label">{{ boundaryLabel }}</div>
    <h3 id="pending-cart-title">加入购物车</h3>
    <p class="action-product">{{ displayName }}</p>
    <dl>
      <div><dt>商品</dt><dd>{{ action.productId }}</dd></div>
      <div><dt>SKU</dt><dd>{{ action.skuId }}</dd></div>
      <div><dt>数量</dt><dd>{{ action.quantity }}</dd></div>
      <div><dt>状态</dt><dd data-testid="action-state">{{ statusLabel }}</dd></div>
      <div><dt>有效期至</dt><dd><time :datetime="action.expiresAt">{{ formatExpiry(action.expiresAt) }}</time></dd></div>
    </dl>
    <p class="price-authority-note">最终价格由商城权威服务计算；当前动作不含价格字段。</p>
    <p v-if="expired && !outcome" class="action-expired" role="alert">确认已过期，请重新发起请求</p>
    <div v-if="presentationState === 'pending'" class="action-controls">
      <button data-testid="confirm-cart" class="button button-primary" type="button" :disabled="busy || expired" @click="confirmAction">
        {{ busy ? '处理中…' : '确认加入' }}
      </button>
      <button data-testid="cancel-cart" class="button button-secondary" type="button" :disabled="busy || expired" @click="cancelAction">取消操作</button>
    </div>
    <div
      v-if="outcome" ref="result" data-testid="action-result" class="action-outcome" :class="`is-${outcome.kind}`"
      :role="outcome.kind === 'error' ? 'alert' : 'status'" tabindex="-1"
    >
      <strong>{{ outcome.message }}</strong>
      <span v-if="outcome.cartItemId !== null">购物车条目：{{ outcome.cartItemId }}</span>
      <span v-if="outcome.traceId">追踪编号：{{ outcome.traceId }}</span>
    </div>
  </section>
</template>
