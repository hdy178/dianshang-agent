import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { AgentSseEvent } from '../api/agent-types'
import { useConversationStore } from './conversation'

const base = { traceId: 'trace-1', conversationId: 7, messageId: 9, occurredAt: '2026-08-09T01:02:03Z' }
type EventWithoutBase<T> = T extends unknown ? Omit<T, keyof typeof base> & Partial<typeof base> : never
const event = (value: EventWithoutBase<AgentSseEvent>) => ({ ...base, ...value }) as AgentSseEvent

describe('conversation store reducer', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('accepts sequence zero then ignores duplicate and stale events', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.delta', sequence: 0, delta: '本' }))
    store.reduce(event({ type: 'message.delta', sequence: 0, delta: '重复' }))
    expect(store.assistantDraft).toBe('本')
    expect(store.lastSequence).toBe(0)
  })

  it.each([0, 1, 5])('accepts %i as a first sequence baseline for live or replay suffix streams', firstSequence => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.delta', sequence: firstSequence, delta: '基线' }))
    expect(store.lastSequence).toBe(firstSequence)
    expect(store.assistantDraft).toBe('基线')
  })

  it('marks a gap and never concatenates an out-of-order delta', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.delta', sequence: 3, delta: '先' }))
    store.reduce(event({ type: 'message.delta', sequence: 5, delta: '越界' }))
    expect(store.assistantDraft).toBe('先')
    expect(store.errorCode).toBe('SSE_SEQUENCE_GAP')
    expect(store.interrupted).toBe(true)
  })

  it('resets per-turn state while preserving final history for a new send', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.delta', sequence: 0, delta: '答案' }))
    store.reduce(event({ type: 'message.completed', sequence: 1, status: 'COMPLETED', usage: null, latencyMs: 10 }))
    store.beginTurn(7)
    expect(store.assistantMessages).toEqual(['答案'])
    expect(store.assistantDraft).toBe('')
    expect(store.lastSequence).toBe(-1)
    expect(store.busy).toBe(true)
  })

  it('tracks message identity, tool lifecycle, artifacts, action and terminal usage', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
    store.reduce(event({ type: 'tool.started', sequence: 1, toolCallId: 21, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    store.reduce(event({ type: 'tool.completed', sequence: 2, toolCallId: 21, toolName: 'searchProducts', toolStatus: 'COMPLETED', durationMs: 12, resultCount: 2 }))
    store.reduce(event({ type: 'artifact.product-cards', sequence: 3, artifactType: 'product-cards', artifactId: 'products-1', products: [{ productId: 1, skuId: 2, name: '鞋', subtitle: null, imageUrl: null, price: 99, stock: 4, inStock: true }] }))
    store.reduce(event({ type: 'artifact.comparison', sequence: 4, artifactType: 'comparison', artifactId: 'comparison-1', comparison: { schemaVersion: 'v1', products: [{ productId: 1, name: '鞋', price: 99, inStock: true }], dimensions: ['重量'], rows: [{ dimension: '重量', values: [{ productId: 1, value: '1kg' }] }], missingProductIds: [], observedAt: base.occurredAt, summary: '较轻' } }))
    store.reduce(event({ type: 'action.required', sequence: 5, action: { pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt, displayName: '鞋' } }))
    store.reduce(event({ type: 'message.completed', sequence: 6, status: 'COMPLETED', latencyMs: 50, usage: { inputCount: 2, outputCount: 3, totalCount: 5, cachedCount: 0 } }))
    expect(store.toolRuns[21]).toMatchObject({ status: 'COMPLETED', resultCount: 2 })
    expect(store.comparison?.rows[0]?.values[0]).toEqual({ productId: 1, value: '1kg' })
    expect(store.pendingAction?.pendingActionId).toBe(5)
    expect(store.usage?.totalCount).toBe(5)
    expect(store.terminal).toBe(true)
    expect(store.busy).toBe(false)
  })

  it('does not invent a tool run for completion without a matching start', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'tool.completed', sequence: 0, toolCallId: 99, toolName: 'searchProducts', toolStatus: 'COMPLETED', durationMs: 1, resultCount: 0 }))
    expect(store.toolRuns[99]).toBeUndefined()
  })

  it('records a matching tool failure but ignores a mismatched tool name', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'tool.started', sequence: 0, toolCallId: 4, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    store.reduce(event({ type: 'tool.failed', sequence: 1, toolCallId: 4, toolName: 'otherTool', toolStatus: 'FAILED', durationMs: 3, errorCode: 'BAD' }))
    expect(store.toolRuns[4]?.status).toBe('STARTED')
    store.reduce(event({ type: 'tool.failed', sequence: 2, toolCallId: 4, toolName: 'searchProducts', toolStatus: 'FAILED', durationMs: 4, errorCode: 'TIMEOUT' }))
    expect(store.toolRuns[4]).toMatchObject({ status: 'FAILED', durationMs: 4, errorCode: 'TIMEOUT' })
  })

  it('interrupts on a conversation, message or trace context mismatch', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
    store.reduce(event({ type: 'message.delta', sequence: 1, conversationId: 8, delta: 'x' }))
    expect(store.errorCode).toBe('SSE_CONTEXT_MISMATCH')
    expect(store.assistantDraft).toBe('')
  })

  it('handles failure and repeated terminals idempotently', () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.failed', sequence: 0, status: 'FAILED', errorCode: 'MODEL_UNAVAILABLE' }))
    store.reduce(event({ type: 'message.failed', sequence: 0, status: 'FAILED', errorCode: 'OTHER' }))
    expect(store.errorCode).toBe('MODEL_UNAVAILABLE')
    expect(store.busy).toBe(false)
    expect(store.terminal).toBe(true)
  })

  it.each(['message.completed', 'message.failed'] as const)('freezes all turn state after %s even when higher sequences arrive', terminalType => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.delta', sequence: 0, delta: '完成前' }))
    if (terminalType === 'message.completed') {
      store.reduce(event({ type: 'message.completed', sequence: 1, status: 'COMPLETED', latencyMs: 2, usage: null }))
    } else {
      store.reduce(event({ type: 'message.failed', sequence: 1, status: 'FAILED', errorCode: 'STOPPED' }))
    }
    const snapshot = {
      lastSequence: store.lastSequence,
      assistantDraft: store.assistantDraft,
      tools: JSON.stringify(store.toolRuns),
      products: JSON.stringify(store.products),
      action: store.pendingAction,
      errorCode: store.errorCode,
    }
    store.reduce(event({ type: 'message.delta', sequence: 2, delta: '不应追加' }))
    store.reduce(event({ type: 'tool.started', sequence: 3, toolCallId: 88, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    store.reduce(event({ type: 'artifact.product-cards', sequence: 4, artifactType: 'product-cards', products: [{ productId: 1, name: '不应出现' }] }))
    store.reduce(event({ type: 'action.required', sequence: 5, action: { pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt } }))
    expect({
      lastSequence: store.lastSequence,
      assistantDraft: store.assistantDraft,
      tools: JSON.stringify(store.toolRuns),
      products: JSON.stringify(store.products),
      action: store.pendingAction,
      errorCode: store.errorCode,
    }).toEqual(snapshot)
  })

  it('send reduces events and always clears busy', async () => {
    const streamMessage = vi.fn(async (_id, _content, onEvent: (value: AgentSseEvent) => void) => {
      onEvent(event({ type: 'message.delta', sequence: 0, delta: '好' }))
      onEvent(event({ type: 'message.completed', sequence: 1, status: 'COMPLETED', usage: null, latencyMs: 2 }))
    })
    const store = useConversationStore({ streamMessage } as never)
    await store.send(7, '你好')
    expect(store.assistantMessages).toEqual(['好'])
    expect(store.busy).toBe(false)
  })

  it('abort is interrupted rather than a generic failure', async () => {
    const streamMessage = vi.fn(async () => { throw Object.assign(new Error('aborted'), { code: 'REQUEST_ABORTED', interrupted: true }) })
    const store = useConversationStore({ streamMessage } as never)
    await store.send(7, '停止')
    expect(store.interrupted).toBe(true)
    expect(store.errorCode).toBeNull()
    expect(store.busy).toBe(false)
  })

  it('actively aborts the installed signal and marks generic stream failures terminal', async () => {
    let signal: AbortSignal | undefined
    const streamMessage = vi.fn(async (_id, _content, _onEvent, value?: AbortSignal) => {
      signal = value
      await new Promise<void>(resolve => value?.addEventListener('abort', () => resolve(), { once: true }))
      throw Object.assign(new Error('aborted'), { name: 'AbortError' })
    })
    const store = useConversationStore({ streamMessage } as never)
    const pending = store.send(7, 'stop')
    store.abort()
    await pending
    expect(signal?.aborted).toBe(true)
    expect(store.interrupted).toBe(true)

    const failureStore = useConversationStore({ streamMessage: vi.fn(async () => { throw Object.assign(new Error('bad'), { code: 'PROTOCOL_BAD' }) }) } as never)
    await failureStore.send(7, 'fail')
    expect(failureStore).toMatchObject({ errorCode: 'PROTOCOL_BAD', terminal: true, busy: false })
  })
})
