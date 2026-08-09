import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AgentApiError } from '../api/agent-client'
import type { AgentSseEvent } from '../api/agent-types'
import { useConversationStore } from './conversation'

const base = { traceId: 'trace-1', conversationId: 7, messageId: 9, occurredAt: '2026-08-09T01:02:03Z' }
type EventWithoutBase<T> = T extends unknown ? Omit<T, keyof typeof base> & Partial<typeof base> : never
const event = (value: EventWithoutBase<AgentSseEvent>) => ({ ...base, ...value }) as AgentSseEvent

describe('conversation store reducer', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    sessionStorage.clear()
  })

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
    expect(store.toolRuns[21]).toMatchObject({ sequence: 1, status: 'COMPLETED', resultCount: 2, occurredAt: base.occurredAt, completedAt: base.occurredAt })
    expect(store.comparison?.rows[0]?.values[0]).toEqual({ productId: 1, value: '1kg' })
    expect(store.pendingAction?.pendingActionId).toBe(5)
    expect(store.usage?.totalCount).toBe(5)
    expect(store.terminal).toBe(true)
    expect(store.busy).toBe(false)
  })

  it('checkpoints only accepted nonterminal events and clears on terminal, stop, selection and new turn', async () => {
    const store = useConversationStore()
    store.reduce(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBe('{"version":1,"conversationId":7,"messageId":9,"lastSequence":0}')
    store.reduce(event({ type: 'message.completed', sequence: 1, status: 'COMPLETED', latencyMs: 2, usage: null }))
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()

    sessionStorage.setItem('mall.agent.reconnect', 'sentinel')
    store.abort()
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
    sessionStorage.setItem('mall.agent.reconnect', 'sentinel')
    store.beginTurn(7)
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('recovers one contiguous explicit suffix without duplicating text, artifacts, tools or user messages', async () => {
    const replayEvents = vi.fn(async (_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
      onEvent(event({ type: 'message.delta', sequence: 2, delta: '重复' }))
      onEvent(event({ type: 'message.delta', sequence: 3, delta: '续写' }))
      onEvent(event({ type: 'message.completed', sequence: 4, status: 'COMPLETED', latencyMs: 8, usage: null }))
    })
    const store = useConversationStore({ replayEvents } as never)
    store.activeConversationId = 7
    store.activeMessageId = 9
    store.lastSequence = 2
    store.assistantDraft = '已有'
    store.messages = [{ id: -1, role: 'USER', content: '帮我选' }]
    store.interrupted = true
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":2}')

    await expect(store.recoverInterrupted()).resolves.toBe(true)
    expect(replayEvents).toHaveBeenCalledWith(7, 9, 2, expect.any(Function), expect.any(AbortSignal))
    expect(store.assistantDraft).toBe('已有续写')
    expect(store.messages.filter(message => message.role === 'USER')).toHaveLength(1)
    expect(store.messages.filter(message => message.role === 'ASSISTANT')).toHaveLength(1)
    expect(store.messages.at(-1)?.content).toBe('已有续写')
    expect(store.lastSequence).toBe(4)
    expect(store.terminal).toBe(true)
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('rejects a first replay jump and freezes every later tool, artifact, action and terminal event', async () => {
    const replayEvents = vi.fn(async (_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
      onEvent(event({ type: 'tool.started', sequence: 5, toolCallId: 21, toolName: 'searchProducts', toolStatus: 'STARTED' }))
      onEvent(event({ type: 'artifact.product-cards', sequence: 6, artifactType: 'product-cards', products: [{ productId: 1, name: '不得采纳' }] }))
      onEvent(event({ type: 'action.required', sequence: 7, action: { pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt } }))
      onEvent(event({ type: 'message.completed', sequence: 8, status: 'COMPLETED', latencyMs: 8, usage: null }))
    })
    const store = useConversationStore({ replayEvents } as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, assistantDraft: '已有', interrupted: true })
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":2}')

    await expect(store.recoverInterrupted()).resolves.toBe(false)

    expect(store).toMatchObject({
      assistantDraft: '已有', lastSequence: 2, toolRuns: {}, products: [], pendingAction: null,
      terminal: false, interrupted: true, errorCode: 'SSE_SEQUENCE_GAP', recoveryAttempted: true,
    })
    expect(store.assistantMessages).toEqual([])
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('rejects a later replay jump without accepting the skipped action or terminal completion', async () => {
    const replayEvents = vi.fn(async (_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
      onEvent(event({ type: 'message.delta', sequence: 3, delta: '连续部分' }))
      onEvent(event({ type: 'action.required', sequence: 5, action: { pendingActionId: 6, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt } }))
      onEvent(event({ type: 'message.completed', sequence: 6, status: 'COMPLETED', latencyMs: 8, usage: null }))
    })
    const store = useConversationStore({ replayEvents } as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, assistantDraft: '已有', interrupted: true })
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":2}')

    await expect(store.recoverInterrupted()).resolves.toBe(false)

    expect(store).toMatchObject({ assistantDraft: '已有连续部分', lastSequence: 3, pendingAction: null, terminal: false, errorCode: 'SSE_SEQUENCE_GAP' })
    expect(store.assistantMessages).toEqual([])
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('marks a live network loss after message identity as recoverable and retains its checkpoint', async () => {
    const streamMessage = vi.fn(async (_conversationId, _content, onEvent: (value: AgentSseEvent) => void) => {
      onEvent(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
      onEvent(event({ type: 'message.delta', sequence: 1, delta: '已保留' }))
      throw new AgentApiError('NETWORK_ERROR')
    })
    const store = useConversationStore({ streamMessage } as never)

    await store.send(7, '帮我选')

    expect(store.interrupted).toBe(true)
    expect(store.terminal).toBe(false)
    expect(store.errorCode).toBeNull()
    expect(store.assistantDraft).toBe('已保留')
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBe('{"version":1,"conversationId":7,"messageId":9,"lastSequence":1}')
  })

  it('freezes a live turn immediately when stop wins against an abort-ignoring stream', async () => {
    let emit!: (value: AgentSseEvent) => void
    let release!: () => void
    let signal: AbortSignal | undefined
    const streamMessage = vi.fn(async (_conversationId, _content, onEvent: (value: AgentSseEvent) => void, currentSignal?: AbortSignal) => {
      emit = onEvent
      signal = currentSignal
      onEvent(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
      onEvent(event({ type: 'message.delta', sequence: 1, delta: '停止前' }))
      await new Promise<void>(resolve => { release = resolve })
    })
    const store = useConversationStore({ streamMessage } as never)
    const turn = store.send(7, '停止测试')
    expect(store.busy).toBe(true)

    store.abort()
    expect(signal?.aborted).toBe(true)
    emit(event({ type: 'message.delta', sequence: 2, delta: '绝不能出现' }))
    emit(event({ type: 'tool.started', sequence: 3, toolCallId: 33, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    emit(event({ type: 'action.required', sequence: 4, action: { pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt } }))
    emit(event({ type: 'message.completed', sequence: 5, status: 'COMPLETED', latencyMs: 5, usage: null }))
    release()

    await expect(turn).resolves.toBe(false)
    expect(store).toMatchObject({
      assistantDraft: '停止前', lastSequence: 1, toolRuns: {}, pendingAction: null,
      busy: false, interrupted: true, terminal: true, recovering: false,
    })
    expect(store.assistantMessages).toEqual([])
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('owns and aborts a manual replay controller, freezing all late replay events', async () => {
    let emit!: (value: AgentSseEvent) => void
    let release!: () => void
    let signal: AbortSignal | undefined
    const replayEvents = vi.fn(async (_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void, currentSignal?: AbortSignal) => {
      emit = onEvent
      signal = currentSignal
      await new Promise<void>(resolve => { release = resolve })
    })
    const store = useConversationStore({ replayEvents } as never)
    Object.assign(store, {
      activeConversationId: 7, activeMessageId: 9, lastSequence: 1,
      assistantDraft: '恢复前', interrupted: true,
    })
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":1}')
    const recovery = store.recoverInterrupted()
    expect(store.busy).toBe(true)

    store.abort()
    expect(signal?.aborted).toBe(true)
    emit(event({ type: 'message.delta', sequence: 2, delta: '绝不能恢复' }))
    emit(event({ type: 'tool.started', sequence: 3, toolCallId: 44, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    emit(event({ type: 'action.required', sequence: 4, action: { pendingActionId: 6, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: base.occurredAt } }))
    emit(event({ type: 'message.completed', sequence: 5, status: 'COMPLETED', latencyMs: 5, usage: null }))
    release()

    await expect(recovery).resolves.toBe(false)
    expect(store).toMatchObject({
      assistantDraft: '恢复前', lastSequence: 1, toolRuns: {}, pendingAction: null,
      busy: false, interrupted: true, terminal: true, recovering: false,
    })
    expect(store.assistantMessages).toEqual([])
    expect(store.messages).toEqual([])
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('ignores a late replay callback after a conversation selection invalidates its generation', async () => {
    let push!: (value: AgentSseEvent) => void
    let finish!: () => void
    const replayEvents = vi.fn((_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
      push = onEvent
      return new Promise<void>(resolve => { finish = resolve })
    })
    const client = {
      replayEvents,
      getConversation: vi.fn(async () => ({
        id: 8, title: '新会话', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: base.occurredAt,
        createdAt: base.occurredAt, updatedAt: base.occurredAt, messages: [],
      })),
    }
    const store = useConversationStore(client as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, assistantDraft: '旧', interrupted: true })
    const recovery = store.recoverInterrupted()
    await store.selectConversation(8)
    push(event({ type: 'message.delta', sequence: 3, delta: '迟到' }))
    finish()
    await recovery
    expect(store.activeConversationId).toBe(8)
    expect(store.assistantDraft).toBe('')
  })

  it.each([401, 404])('maps non-retryable recovery HTTP %s safely and allows no second attempt', async status => {
    const replayEvents = vi.fn(async () => { throw new AgentApiError(status === 429 ? 'RATE_LIMITED' : 'RESOURCE_HIDDEN', status) })
    const store = useConversationStore({ replayEvents } as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, assistantDraft: '已有', interrupted: true })
    await expect(store.recoverInterrupted()).resolves.toBe(false)
    expect(store.errorCode).toBe('RECOVERY_RESTART_REQUIRED')
    await expect(store.recoverInterrupted()).resolves.toBe(false)
    expect(replayEvents).toHaveBeenCalledOnce()
  })

  it('allows a deliberate retry after a transient failure, rejects a concurrent click and ignores the old attempt callback', async () => {
    let staleEvent!: (value: AgentSseEvent) => void
    let currentEvent!: (value: AgentSseEvent) => void
    let finishSecond!: () => void
    const replayEvents = vi.fn()
      .mockImplementationOnce(async (_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
        staleEvent = onEvent
        throw new AgentApiError('RATE_LIMITED', 429)
      })
      .mockImplementationOnce((_conversationId, _messageId, _lastSequence, onEvent: (value: AgentSseEvent) => void) => {
        currentEvent = onEvent
        return new Promise<void>(resolve => { finishSecond = resolve })
      })
    const store = useConversationStore({ replayEvents } as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, assistantDraft: '已有', interrupted: true })

    await expect(store.recoverInterrupted()).resolves.toBe(false)
    expect(store).toMatchObject({ recoveryAttempted: false, recovering: false, errorCode: 'RECOVERY_RATE_LIMITED' })

    const second = store.recoverInterrupted()
    await expect(store.recoverInterrupted()).resolves.toBe(false)
    staleEvent(event({ type: 'message.delta', sequence: 3, delta: '迟到污染' }))
    currentEvent(event({ type: 'message.delta', sequence: 3, delta: '恢复成功' }))
    currentEvent(event({ type: 'message.completed', sequence: 4, status: 'COMPLETED', latencyMs: 8, usage: null }))
    finishSecond()

    await expect(second).resolves.toBe(true)
    expect(replayEvents).toHaveBeenCalledTimes(2)
    expect(store.assistantDraft).toBe('已有恢复成功')
    expect(store.errorCode).toBeNull()
  })

  it('keeps an application-level rate-limit recovery failure manually retryable without an HTTP status', async () => {
    const store = useConversationStore({ replayEvents: vi.fn(async () => { throw new AgentApiError('RATE_LIMITED') }) } as never)
    Object.assign(store, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, interrupted: true })

    await expect(store.recoverInterrupted()).resolves.toBe(false)

    expect(store).toMatchObject({ errorCode: 'RECOVERY_RATE_LIMITED', recoveryAttempted: false, recovering: false })
  })

  it('restores one matching owner-loaded startup checkpoint and removes a cross-conversation checkpoint', async () => {
    const detail = {
      id: 7, title: '恢复会话', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: base.occurredAt,
      createdAt: base.occurredAt, updatedAt: base.occurredAt,
      messages: [{ id: 9, role: 'ASSISTANT', content: '', totalLatencyMs: null, errorCode: null, createdAt: base.occurredAt }],
    }
    const client = {
      listConversations: vi.fn(async () => ({ items: [{ ...detail, messages: undefined }], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => detail),
    }
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":4}')
    const store = useConversationStore(client as never)
    await store.loadConversations()
    expect(client.getConversation).toHaveBeenCalledWith(7)
    expect(store).toMatchObject({ activeConversationId: 7, activeMessageId: 9, lastSequence: -1, interrupted: true })

    setActivePinia(createPinia())
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":99,"messageId":9,"lastSequence":4}')
    const other = useConversationStore({
      listConversations: vi.fn(async () => ({ items: [{ ...detail, messages: undefined }], page: 0, size: 20, hasNext: false })),
    } as never)
    await other.loadConversations()
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('rebuilds a pending response from event zero after a page reload', async () => {
    const detail = {
      id: 7, title: '恢复会话', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: base.occurredAt,
      createdAt: base.occurredAt, updatedAt: base.occurredAt,
      messages: [{ id: 9, role: 'ASSISTANT', content: '', totalLatencyMs: null, errorCode: null, createdAt: base.occurredAt }],
    }
    const replayEvents = vi.fn(async (_conversationId, _messageId, after, onEvent: (value: AgentSseEvent) => void) => {
      expect(after).toBe(-1)
      onEvent(event({ type: 'message.started', sequence: 0, status: 'STARTED' }))
      onEvent(event({ type: 'message.delta', sequence: 1, delta: '刷新前' }))
      onEvent(event({ type: 'message.delta', sequence: 2, delta: '与刷新后' }))
      onEvent(event({ type: 'message.completed', sequence: 3, status: 'COMPLETED', latencyMs: 10, usage: null }))
    })
    const client = {
      listConversations: vi.fn(async () => ({ items: [{ ...detail, messages: undefined }], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => detail), replayEvents,
    }
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":2}')
    const store = useConversationStore(client as never)

    await store.loadConversations()
    await expect(store.recoverInterrupted()).resolves.toBe(true)

    expect(store.assistantDraft).toBe('刷新前与刷新后')
    expect(store.messages.at(-1)?.content).toBe('刷新前与刷新后')
  })

  it.each([
    ['deleted', []],
    ['user message', [{ id: 9, role: 'USER', content: '用户输入', totalLatencyMs: null, errorCode: null, createdAt: base.occurredAt }]],
    ['completed assistant', [{ id: 9, role: 'ASSISTANT', content: '已完成', totalLatencyMs: 20, errorCode: null, createdAt: base.occurredAt }]],
    ['failed assistant', [{ id: 9, role: 'ASSISTANT', content: '', totalLatencyMs: 20, errorCode: 'MODEL_FAILED', createdAt: base.occurredAt }]],
  ])('rejects a same-conversation %s checkpoint that is not a pending assistant', async (_name, messages) => {
    const detail = {
      id: 7, title: '会话', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: base.occurredAt,
      createdAt: base.occurredAt, updatedAt: base.occurredAt, messages,
    }
    const client = {
      listConversations: vi.fn(async () => ({ items: [{ ...detail, messages: undefined }], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => detail),
    }
    sessionStorage.setItem('mall.agent.reconnect', '{"version":1,"conversationId":7,"messageId":9,"lastSequence":4}')
    const store = useConversationStore(client as never)

    await store.loadConversations()

    expect(store).toMatchObject({ activeConversationId: 7, activeMessageId: null, lastSequence: -1, interrupted: false })
    expect(sessionStorage.getItem('mall.agent.reconnect')).toBeNull()
  })

  it('closes incomplete and generic recovery failures with stable guidance', async () => {
    const incomplete = useConversationStore({ replayEvents: vi.fn(async () => undefined) } as never)
    Object.assign(incomplete, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, interrupted: true })
    await expect(incomplete.recoverInterrupted()).resolves.toBe(false)
    expect(incomplete.errorCode).toBe('RECOVERY_INCOMPLETE')
    expect(incomplete.recoveryAttempted).toBe(false)

    setActivePinia(createPinia())
    const failed = useConversationStore({ replayEvents: vi.fn(async () => { throw new AgentApiError('NETWORK_ERROR') }) } as never)
    Object.assign(failed, { activeConversationId: 7, activeMessageId: 9, lastSequence: 2, interrupted: true })
    await expect(failed.recoverInterrupted()).resolves.toBe(false)
    expect(failed.errorCode).toBe('RECOVERY_FAILED')
    expect(failed.recoveryAttempted).toBe(false)
  })

  it('hydrates historical artifacts but restores actions only from the authoritative pending endpoint', async () => {
    const detail = {
      id: 7, title: '历史会话', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: base.occurredAt,
      createdAt: base.occurredAt, updatedAt: base.occurredAt,
      messages: [{
        id: 9, role: 'ASSISTANT', content: '历史推荐', createdAt: base.occurredAt,
        structuredContent: {
          schemaVersion: 'v1', artifacts: [{ artifactType: 'product-cards', products: [{ productId: 1, name: '历史商品' }] }],
          actions: [{
            pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART',
            status: 'PENDING', expiresAt: '2020-01-01T00:00:00Z', displayName: '已处理商品',
          }],
        },
      }],
    }
    const current = {
      pendingActionId: 6, productId: 2, skuId: 3, quantity: 1, actionType: 'ADD_TO_CART' as const,
      status: 'PENDING' as const, expiresAt: '2099-01-01T00:00:00Z',
    }
    const store = useConversationStore({
      getConversation: vi.fn(async () => detail), getPendingAction: vi.fn(async () => current),
    } as never)

    await store.selectConversation(7)

    expect(store.messages.at(-1)?.content).toBe('历史推荐')
    expect(store.products.at(-1)?.name).toBe('历史商品')
    expect(store.pendingAction).toEqual(current)
  })

  it('delegates action mutations only through the injected client', async () => {
    const client = {
      confirmAction: vi.fn(async () => ({ actionId: 5, cartItemId: null, quantity: 1, replayed: false })),
      cancelAction: vi.fn(async () => undefined),
    }
    const store = useConversationStore(client as never)
    await expect(store.confirmPendingAction(5)).resolves.toMatchObject({ actionId: 5 })
    await expect(store.cancelPendingAction(5)).resolves.toBeUndefined()
    expect(client.confirmAction).toHaveBeenCalledWith(5)
    expect(client.cancelAction).toHaveBeenCalledWith(5)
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

describe('conversation workbench orchestration', () => {
  beforeEach(() => setActivePinia(createPinia()))
  const now = '2026-08-09T01:02:03Z'
  const summary = (id: number, title = `会话 ${id}`) => ({
    id, title, status: 'ACTIVE', modelMode: 'AI', lastActiveAt: now, createdAt: now, updatedAt: now,
  })

  it('coalesces concurrent list loads and exposes empty and error states', async () => {
    let release!: (value: { items: never[], page: number, size: number, hasNext: boolean }) => void
    const listConversations = vi.fn(() => new Promise(resolve => { release = resolve }))
    const store = useConversationStore({ listConversations } as never)
    const first = store.loadConversations()
    const duplicate = store.loadConversations()
    expect(store.listStatus).toBe('loading')
    expect(listConversations).toHaveBeenCalledOnce()
    release({ items: [], page: 0, size: 20, hasNext: false })
    await Promise.all([first, duplicate])
    expect(store.listStatus).toBe('empty')

    setActivePinia(createPinia())
    const failed = useConversationStore({ listConversations: vi.fn(async () => { throw new Error('offline') }) } as never)
    await failed.loadConversations()
    expect(failed.listStatus).toBe('error')
  })

  it('normalizes blank create titles, avoids duplicates and recovers from create failure', async () => {
    const createConversation = vi.fn(async () => summary(4, '新导购会话'))
    const getConversation = vi.fn(async () => ({ ...summary(4, '新导购会话'), messages: [] }))
    const store = useConversationStore({ createConversation, getConversation } as never)
    store.conversations = [summary(4, '已有标题')]
    await expect(store.createConversation('   ')).resolves.toMatchObject({ id: 4 })
    expect(createConversation).toHaveBeenCalledWith('新导购会话')
    expect(store.conversations).toHaveLength(1)
    expect(store.creating).toBe(false)

    setActivePinia(createPinia())
    const failed = useConversationStore({ createConversation: vi.fn(async () => { throw new Error('offline') }) } as never)
    await expect(failed.createConversation('失败会话')).resolves.toBeNull()
    expect(failed).toMatchObject({ creating: false, listStatus: 'error' })
  })

  it('filters server-only history roles and reports detail failures without stale overwrite', async () => {
    let releaseFirst!: (value: unknown) => void
    const getConversation = vi.fn((id: number) => id === 1
      ? new Promise(resolve => { releaseFirst = resolve })
      : Promise.resolve({
          ...summary(2), messages: [
            { id: 20, role: 'USER', content: '用户问题', createdAt: now },
            { id: 21, role: 'SYSTEM', content: '内部提示', createdAt: now },
            { id: 22, role: 'ASSISTANT', content: '公开回答', createdAt: now },
          ],
        }))
    const store = useConversationStore({ getConversation } as never)
    const stale = store.selectConversation(1)
    await store.selectConversation(2)
    releaseFirst({ ...summary(1), messages: [] })
    await stale
    expect(store.activeConversationId).toBe(2)
    expect(store.messages.map(message => message.content)).toEqual(['用户问题', '公开回答'])

    setActivePinia(createPinia())
    const failed = useConversationStore({ getConversation: vi.fn(async () => { throw new Error('missing') }) } as never)
    await failed.selectConversation(9)
    expect(failed.detailStatus).toBe('error')
  })

  it('hydrates only the latest validated historical artifacts and treats action history as non-executable', async () => {
    const olderProducts = [{ productId: 1, name: '旧商品' }]
    const latestProducts = [{ productId: 2, name: '最新商品', price: 0, inStock: true }]
    const comparison = {
      schemaVersion: 'v1' as const,
      products: [{ productId: 2, name: '最新商品', price: 0, inStock: true }],
      dimensions: ['价格'], rows: [{ dimension: '价格', values: [{ productId: 2, value: 0 }] }],
      missingProductIds: [], observedAt: now, summary: '有效对比',
    }
    const action = { pendingActionId: 8, productId: 2, skuId: 22, quantity: 1, actionType: 'ADD_TO_CART' as const, status: 'PENDING' as const, expiresAt: now }
    const getConversation = vi.fn(async () => ({
      ...summary(5), messages: [
        { id: 1, role: 'SYSTEM', content: '绝不能展示', structuredContent: null, createdAt: now },
        { id: 2, role: 'ASSISTANT', content: '旧回答', structuredContent: { schemaVersion: 'v1', artifacts: [{ artifactType: 'product-cards', products: olderProducts }], actions: [] }, createdAt: now },
        { id: 3, role: 'TOOL', content: '{"secret":"绝不能展示"}', structuredContent: null, createdAt: now },
        { id: 4, role: 'ASSISTANT', content: '最新回答', structuredContent: { schemaVersion: 'v1', artifacts: [{ artifactType: 'product-cards', products: latestProducts }, { artifactType: 'comparison', comparison }], actions: [action] }, createdAt: now },
      ],
    }))
    const store = useConversationStore({ getConversation } as never)

    await store.selectConversation(5)

    expect(store.messages.map(message => message.content)).toEqual(['旧回答', '最新回答'])
    expect(store.products).toEqual(latestProducts)
    expect(store.comparison).toEqual(comparison)
    expect(store.pendingAction).toBeNull()
    expect(JSON.stringify(store.$state)).not.toContain('secret')
    expect(store.toolRuns).toEqual({})
  })

  it('clears hydrated artifacts, actions, trace and usage when a new turn begins', async () => {
    const streamMessage = vi.fn(async () => undefined)
    const store = useConversationStore({ streamMessage } as never)
    store.activeConversationId = 7
    store.products = [{ productId: 1, name: '历史商品' }]
    store.comparison = { schemaVersion: 'v1', products: [], dimensions: [], rows: [], missingProductIds: [], observedAt: now, summary: '历史对比' }
    store.pendingAction = { pendingActionId: 5, productId: 1, skuId: 2, quantity: 1, actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt: now }
    store.toolRuns = { 1: { toolCallId: 1, sequence: 1, toolName: 'searchProducts', status: 'COMPLETED', durationMs: 1, resultCount: 1, errorCode: null, occurredAt: now, completedAt: now } }
    store.usage = { inputCount: 1, outputCount: 1, totalCount: 2, cachedCount: null }

    await store.sendActive('开始新一轮')

    expect(store).toMatchObject({ products: [], comparison: null, pendingAction: null, toolRuns: {}, usage: null })
  })

  it('rejects invalid or conflicting sends and retries only a recorded failure', async () => {
    const streamMessage = vi.fn(async () => undefined)
    const store = useConversationStore({ streamMessage } as never)
    await expect(store.sendActive('无会话')).resolves.toBe(false)
    store.activeConversationId = 7
    store.busy = true
    await expect(store.sendActive('忙碌')).resolves.toBe(false)
    store.busy = false
    await expect(store.sendActive('   ')).resolves.toBe(false)
    await expect(store.sendActive('x'.repeat(2001))).resolves.toBe(false)
    await expect(store.retryFailed()).resolves.toBe(false)
    expect(streamMessage).not.toHaveBeenCalled()
  })

  it('isolates a newly selected conversation from an old stream that ignores abort', async () => {
    let oldEvent!: (value: AgentSseEvent) => void
    let releaseOld!: () => void
    let oldSignal: AbortSignal | undefined
    const streamMessage = vi.fn(async (_id, _content, onEvent, signal?: AbortSignal) => {
      oldEvent = onEvent
      oldSignal = signal
      await new Promise<void>(resolve => { releaseOld = resolve })
    })
    const getConversation = vi.fn(async (id: number) => ({
      ...summary(id), messages: [{ id: 200, role: 'ASSISTANT', content: '新会话历史', createdAt: now }],
    }))
    const store = useConversationStore({ streamMessage, getConversation } as never)
    store.activeConversationId = 1
    const oldSend = store.sendActive('旧会话问题')
    expect(store.busy).toBe(true)

    await store.selectConversation(2)
    expect(oldSignal?.aborted).toBe(true)
    expect(store).toMatchObject({
      activeConversationId: 2, activeMessageId: null, traceId: null,
      assistantDraft: '', assistantMessages: [], busy: false, terminal: false,
      interrupted: false, errorCode: null, toolRuns: {}, products: [], comparison: null,
      pendingAction: null, usage: null, lastSequence: -1, abortController: null,
    })

    oldEvent(event({ type: 'message.delta', sequence: 0, conversationId: 1, delta: '绝不能串入' }))
    oldEvent(event({ type: 'tool.started', sequence: 1, conversationId: 1, toolCallId: 90, toolName: 'searchProducts', toolStatus: 'STARTED' }))
    oldEvent(event({ type: 'artifact.product-cards', sequence: 2, conversationId: 1, artifactType: 'product-cards', products: [{ productId: 99, name: '旧商品' }] }))
    oldEvent(event({ type: 'message.completed', sequence: 3, conversationId: 1, status: 'COMPLETED', latencyMs: 3, usage: null }))
    releaseOld()
    await oldSend

    expect(store.messages.map(message => message.content)).toEqual(['新会话历史'])
    expect(store).toMatchObject({
      activeConversationId: 2, activeMessageId: null, traceId: null,
      assistantDraft: '', assistantMessages: [], busy: false, terminal: false,
      interrupted: false, errorCode: null, toolRuns: {}, products: [], comparison: null,
      pendingAction: null, usage: null, lastSequence: -1, abortController: null,
      lastFailedContent: null,
    })
  })
})
