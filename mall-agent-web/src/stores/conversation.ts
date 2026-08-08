import { defineStore } from 'pinia'
import { createAgentClient, type AgentClient } from '../api/agent-client'
import type {
  AgentSseEvent, PendingCartAction, ProductCard, ProductComparison, TokenUsage,
} from '../api/agent-types'

export interface ToolRun {
  toolCallId: number
  toolName: string
  status: 'STARTED' | 'COMPLETED' | 'FAILED'
  durationMs: number | null
  resultCount: number | null
  errorCode: string | null
}

interface ConversationState {
  activeConversationId: number | null
  activeMessageId: number | null
  traceId: string | null
  assistantDraft: string
  assistantMessages: string[]
  busy: boolean
  terminal: boolean
  interrupted: boolean
  errorCode: string | null
  toolRuns: Record<number, ToolRun>
  products: ProductCard[]
  comparison: ProductComparison | null
  pendingAction: PendingCartAction | null
  usage: TokenUsage | null
  lastSequence: number
  abortController: AbortController | null
}

const clients = new WeakMap<object, Pick<AgentClient, 'streamMessage'>>()
const defaultClient = createAgentClient()
const terminalTypes = new Set<AgentSseEvent['type']>(['message.completed', 'message.failed'])

const internalUseConversationStore = defineStore('agent-conversation', {
  state: (): ConversationState => ({
    activeConversationId: null, activeMessageId: null, traceId: null,
    assistantDraft: '', assistantMessages: [], busy: false, terminal: false,
    interrupted: false, errorCode: null, toolRuns: {}, products: [], comparison: null,
    pendingAction: null, usage: null, lastSequence: -1, abortController: null,
  }),
  actions: {
    beginTurn(conversationId: number) {
      this.activeConversationId = conversationId
      this.activeMessageId = null
      this.traceId = null
      this.assistantDraft = ''
      this.busy = true
      this.terminal = false
      this.interrupted = false
      this.errorCode = null
      this.toolRuns = {}
      this.products = []
      this.comparison = null
      this.pendingAction = null
      this.usage = null
      this.lastSequence = -1
      this.abortController = new AbortController()
    },
    reduce(event: AgentSseEvent) {
      if (event.sequence <= this.lastSequence) return
      if (this.terminal && terminalTypes.has(event.type)) return
      if (this.lastSequence >= 0 && event.sequence > this.lastSequence + 1) {
        this.errorCode = 'SSE_SEQUENCE_GAP'
        this.interrupted = true
        this.busy = false
        return
      }
      if (this.activeConversationId !== null && event.conversationId !== this.activeConversationId) {
        this.errorCode = 'SSE_CONTEXT_MISMATCH'
        this.interrupted = true
        this.busy = false
        return
      }
      if (this.activeMessageId !== null && event.messageId !== this.activeMessageId) {
        this.errorCode = 'SSE_CONTEXT_MISMATCH'
        this.interrupted = true
        this.busy = false
        return
      }
      if (this.traceId !== null && event.traceId !== this.traceId) {
        this.errorCode = 'SSE_CONTEXT_MISMATCH'
        this.interrupted = true
        this.busy = false
        return
      }
      this.lastSequence = event.sequence
      this.activeConversationId = event.conversationId
      this.activeMessageId = event.messageId
      this.traceId = event.traceId
      switch (event.type) {
        case 'message.delta': this.assistantDraft += event.delta; break
        case 'tool.started':
          this.toolRuns[event.toolCallId] = {
            toolCallId: event.toolCallId, toolName: event.toolName, status: 'STARTED',
            durationMs: null, resultCount: null, errorCode: null,
          }
          break
        case 'tool.completed': {
          const run = this.toolRuns[event.toolCallId]
          if (run?.toolName === event.toolName) Object.assign(run, { status: 'COMPLETED', durationMs: event.durationMs, resultCount: event.resultCount })
          break
        }
        case 'tool.failed': {
          const run = this.toolRuns[event.toolCallId]
          if (run?.toolName === event.toolName) Object.assign(run, { status: 'FAILED', durationMs: event.durationMs, errorCode: event.errorCode })
          break
        }
        case 'artifact.product-cards': this.products = event.products; break
        case 'artifact.comparison': this.comparison = event.comparison; break
        case 'action.required': this.pendingAction = event.action; break
        case 'message.completed':
          if (this.assistantDraft) this.assistantMessages.push(this.assistantDraft)
          this.usage = event.usage ?? null
          this.terminal = true
          this.busy = false
          break
        case 'message.failed':
          this.errorCode = event.errorCode
          this.terminal = true
          this.busy = false
          break
        case 'message.started': break
      }
    },
    abort() { this.abortController?.abort() },
    async send(conversationId: number, content: string) {
      this.beginTurn(conversationId)
      const controller = this.abortController
      try {
        const client = clients.get(this) ?? defaultClient
        await client.streamMessage(conversationId, content, event => this.reduce(event), controller?.signal)
      } catch (failure) {
        const error = failure as { code?: string, interrupted?: boolean, name?: string }
        if (error.interrupted || error.code === 'REQUEST_ABORTED' || error.name === 'AbortError') {
          this.interrupted = true
          this.errorCode = null
        } else {
          this.errorCode = error.code ?? 'STREAM_FAILED'
          this.terminal = true
        }
      } finally {
        this.busy = false
        if (this.abortController === controller) this.abortController = null
      }
    },
  },
})

export function useConversationStore(client: Pick<AgentClient, 'streamMessage'> = defaultClient) {
  const store = internalUseConversationStore()
  clients.set(store, client)
  return store
}
