<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { ActionConfirmation, AgentActionType, PendingCartAction } from '../../api/agent-types'

const props = defineProps<{
  action: PendingCartAction
  confirm: (actionId: number, actionType?: AgentActionType) => Promise<ActionConfirmation>
  cancel: (actionId: number, actionType?: AgentActionType) => Promise<void>
}>()

function goToStorefront(destination: 'cart' | 'orders') {
  if (typeof window === 'undefined') return
  const embedded = new URLSearchParams(window.location.search).get('embedded') === '1'
  if (embedded && window.parent !== window) {
    window.parent.postMessage({ type: 'mall:agent:navigate', path: destination }, window.location.origin)
    return
  }
  window.location.assign(destination === 'cart' ? '/#/pages/cart/cart' : '/#/pages/order/order')
}

type Outcome = {
  kind: 'success' | 'cancelled' | 'error'
  message: string
  traceId: string | null
  cartItemId: number | null
  resultId: number | null
}
type PresentationState = 'pending' | 'success' | 'cancelled' | 'expired'
const busy = ref(false)
const outcome = ref<Outcome | null>(null)
const result = ref<HTMLElement | null>(null)
const expired = computed(() => Date.parse(props.action.expiresAt) <= Date.now())
const isCart = computed(() => props.action.actionType === 'ADD_TO_CART')
const isOrder = computed(() => props.action.actionType === 'CREATE_ORDER')
const displayName = computed(() => props.action.displayName?.trim()
  || (isCart.value ? `商品 ${props.action.productId}` : isOrder.value ? '创建商城订单' : '转接店铺人工客服'))
const title = computed(() => isCart.value ? '加入购物车' : isOrder.value ? '创建订单' : '转接人工客服')
const confirmLabel = computed(() => isCart.value ? '确认加入' : isOrder.value ? '确认下单' : '确认转接')
const authorityNote = computed(() => {
  if (isCart.value) return '最终价格由商城权威服务计算；当前动作不含价格字段。'
  if (isOrder.value) return '确认后将按结算预览创建订单；实际金额、库存与优惠以商城权威服务为准。'
  return '确认后将转接到该商品或订单所属店铺的人工客服队列。'
})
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
    const receipt = await props.confirm(props.action.pendingActionId, props.action.actionType)
    const message = isCart.value
      ? (receipt.replayed || receipt.quantity === 0 ? '该操作已完成' : '已加入购物车')
      : isOrder.value ? '订单已创建' : '已转接店铺人工客服'
    outcome.value = {
      kind: 'success',
      message,
      traceId: null,
      cartItemId: receipt.cartItemId ?? null,
      resultId: receipt.resultId ?? null,
    }
  } catch (failure) {
    outcome.value = { kind: 'error', ...safeFailure(failure), cartItemId: null, resultId: null }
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
    await props.cancel(props.action.pendingActionId, props.action.actionType)
    outcome.value = { kind: 'cancelled', message: '操作已取消', traceId: null, cartItemId: null, resultId: null }
  } catch (failure) {
    outcome.value = { kind: 'error', ...safeFailure(failure), cartItemId: null, resultId: null }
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
    <h3 id="pending-cart-title">{{ title }}</h3>
    <p class="action-product">{{ displayName }}</p>
    <dl>
      <div v-if="isCart"><dt>商品</dt><dd>{{ action.productId }}</dd></div>
      <div v-if="isCart"><dt>SKU</dt><dd>{{ action.skuId }}</dd></div>
      <div v-if="isCart"><dt>数量</dt><dd>{{ action.quantity }}</dd></div>
      <div v-else><dt>操作</dt><dd>{{ action.actionType }}</dd></div>
      <div><dt>状态</dt><dd data-testid="action-state">{{ statusLabel }}</dd></div>
      <div><dt>有效期至</dt><dd><time :datetime="action.expiresAt">{{ formatExpiry(action.expiresAt) }}</time></dd></div>
    </dl>
    <p class="price-authority-note">{{ authorityNote }}</p>
    <p v-if="expired && !outcome" class="action-expired" role="alert">确认已过期，请重新发起请求</p>
    <div v-if="presentationState === 'pending'" class="action-controls">
      <button data-testid="confirm-cart" class="button button-primary" type="button" :disabled="busy || expired" @click="confirmAction">
        {{ busy ? '处理中…' : confirmLabel }}
      </button>
      <button data-testid="cancel-cart" class="button button-secondary" type="button" :disabled="busy || expired" @click="cancelAction">取消操作</button>
    </div>
    <div
      v-if="outcome" ref="result" data-testid="action-result" class="action-outcome" :class="`is-${outcome.kind}`"
      :role="outcome.kind === 'error' ? 'alert' : 'status'" tabindex="-1"
    >
      <strong>{{ outcome.message }}</strong>
      <span v-if="outcome.cartItemId !== null">购物车条目：{{ outcome.cartItemId }}</span>
      <span v-if="outcome.resultId !== null">业务编号：{{ outcome.resultId }}</span>
      <span v-if="outcome.traceId">追踪编号：{{ outcome.traceId }}</span>
      <button v-if="outcome.kind === 'success' && (isCart || isOrder)" class="button button-primary" type="button" @click="goToStorefront(isCart ? 'cart' : 'orders')">
        {{ isCart ? '去购物车结算' : '查看我的订单' }}
      </button>
    </div>
  </section>
</template>
