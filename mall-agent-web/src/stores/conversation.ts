import { defineStore } from 'pinia'
import { createAgentClient, type AgentClient } from '../api/agent-client'
import type {
  AgentSseEvent, ConversationDetail, ConversationSummary, PendingCartAction, ProductCard, ProductComparison, TokenUsage,
} from '../api/agent-types'
import { clearAgentCheckpoint, readAgentCheckpoint, writeAgentCheckpoint } from '../composables/useAgentReconnect'

export interface ConversationMessage {
  id: number
  role: 'USER' | 'ASSISTANT'
  content: string
  createdAt?: string
}

export interface ToolRun {
  toolCallId: number
  sequence: number
  toolName: string
  status: 'STARTED' | 'COMPLETED' | 'FAILED'
  durationMs: number | null
  resultCount: number | null
  errorCode: string | null
  occurredAt: string
  completedAt: string | null
}

interface ConversationState {
  conversations: ConversationSummary[]
  messages: ConversationMessage[]
  activeConversationTitle: string | null
  listStatus: 'idle' | 'loading' | 'ready' | 'empty' | 'error'
  detailStatus: 'idle' | 'loading' | 'ready' | 'error'
  creating: boolean
  lastFailedContent: string | null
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
  turnGeneration: number
  recovering: boolean
  recoveryAttempted: boolean
}

const clients = new WeakMap<object, AgentClient>()
const defaultClient = createAgentClient()

const internalUseConversationStore = defineStore('agent-conversation', {
  state: (): ConversationState => ({
    conversations: [], messages: [], activeConversationTitle: null,
    listStatus: 'idle', detailStatus: 'idle', creating: false, lastFailedContent: null,
    activeConversationId: null, activeMessageId: null, traceId: null,
    assistantDraft: '', assistantMessages: [], busy: false, terminal: false,
    interrupted: false, errorCode: null, toolRuns: {}, products: [], comparison: null,
    pendingAction: null, usage: null, lastSequence: -1, abortController: null,
    turnGeneration: 0, recovering: false, recoveryAttempted: false,
  }),
  actions: {
    client(): AgentClient { return clients.get(this) ?? defaultClient },
    async loadConversations() {
      if (this.listStatus === 'loading') return
      this.listStatus = 'loading'
      try {
        const page = await this.client().listConversations()
        this.conversations = page.items
        this.listStatus = page.items.length > 0 ? 'ready' : 'empty'
        const checkpoint = readAgentCheckpoint()
        if (checkpoint && this.activeConversationId === null) {
          if (page.items.some(item => item.id === checkpoint.conversationId)) {
            await this.selectConversation(checkpoint.conversationId, true)
          } else clearAgentCheckpoint()
        }
      } catch (error) {
        this.listStatus = 'error'
        this.errorCode = error instanceof Error ? error.message : 'CONVERSATION_LIST_FAILED'
      }
    },
    async createConversation(title: string): Promise<ConversationSummary | null> {
      if (this.creating) return null
      this.creating = true
      try {
        const normalizedTitle = title.trim().slice(0, 120) || '新导购会话'
        const created = await this.client().createConversation(normalizedTitle)
        if (!this.conversations.some(item => item.id === created.id)) this.conversations.unshift(created)
        this.listStatus = 'ready'
        await this.selectConversation(created.id)
        return created
      } catch (error) {
        if (this.conversations.length === 0) this.listStatus = 'error'
        this.errorCode = error instanceof Error ? error.message : 'CONVERSATION_CREATE_FAILED'
        return null
      } finally { this.creating = false }
    },
    async selectConversation(conversationId: number, preserveCheckpoint = false) {
      const previousController = this.abortController
      this.turnGeneration += 1
      const selectionGeneration = this.turnGeneration
      this.clearTurnState(true, preserveCheckpoint)
      previousController?.abort()
      this.activeConversationId = conversationId
      this.activeConversationTitle = this.conversations.find(item => item.id === conversationId)?.title ?? null
      this.detailStatus = 'loading'
      this.messages = []
      try {
        const detail: ConversationDetail = await this.client().getConversation(conversationId)
        if (this.activeConversationId !== conversationId || this.turnGeneration !== selectionGeneration) return
        this.activeConversationTitle = detail.title
        this.messages = detail.messages
          .filter(message => message.role === 'USER' || message.role === 'ASSISTANT')
          .map(message => ({ id: message.id, role: message.role as 'USER' | 'ASSISTANT', content: message.content, createdAt: message.createdAt }))
        for (const message of detail.messages) {
          if (message.role !== 'ASSISTANT' || !message.structuredContent) continue
          for (const artifact of message.structuredContent.artifacts) {
            if (artifact.artifactType === 'product-cards') this.products = artifact.products
            else this.comparison = artifact.comparison
          }
        }
        const getPendingAction = this.client().getPendingAction
        if (typeof getPendingAction === 'function') {
          try {
            const pending = await getPendingAction.call(this.client(), conversationId)
            if (this.activeConversationId !== conversationId || this.turnGeneration !== selectionGeneration) return
            this.pendingAction = pending
          } catch {
            this.pendingAction = null
          }
        }
        if (preserveCheckpoint) {
          const checkpoint = readAgentCheckpoint()
          const pendingAssistant = checkpoint?.conversationId === conversationId
            ? detail.messages.find(message => message.id === checkpoint.messageId
              && message.role === 'ASSISTANT'
              && message.totalLatencyMs == null
              && message.errorCode == null)
            : undefined
          if (checkpoint && pendingAssistant) {
            this.activeMessageId = checkpoint.messageId
            this.lastSequence = -1
            this.interrupted = true
          } else clearAgentCheckpoint()
        }
        this.detailStatus = 'ready'
      } catch {
        if (this.activeConversationId === conversationId && this.turnGeneration === selectionGeneration) this.detailStatus = 'error'
      }
    },
    clearTurnState(clearAssistantHistory = false, preserveCheckpoint = false) {
      if (!preserveCheckpoint) clearAgentCheckpoint()
      this.activeMessageId = null
      this.traceId = null
      this.assistantDraft = ''
      if (clearAssistantHistory) this.assistantMessages = []
      this.busy = false
      this.terminal = false
      this.interrupted = false
      this.errorCode = null
      this.toolRuns = {}
      this.products = []
      this.comparison = null
      this.pendingAction = null
      this.usage = null
      this.lastSequence = -1
      this.abortController = null
      this.lastFailedContent = null
      this.recovering = false
      this.recoveryAttempted = false
    },
    beginTurn(conversationId: number) {
      const previousController = this.abortController
      this.turnGeneration += 1
      this.clearTurnState()
      previousController?.abort()
      this.activeConversationId = conversationId
      this.busy = true
      this.abortController = new AbortController()
    },
    reduce(event: AgentSseEvent) {
      if (event.sequence <= this.lastSequence) return
      if (this.terminal) return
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
            toolCallId: event.toolCallId, sequence: event.sequence, toolName: event.toolName, status: 'STARTED',
            durationMs: null, resultCount: null, errorCode: null,
            occurredAt: event.occurredAt, completedAt: null,
          }
          break
        case 'tool.completed': {
          const run = this.toolRuns[event.toolCallId]
          if (run?.toolName === event.toolName) Object.assign(run, { status: 'COMPLETED', durationMs: event.durationMs, resultCount: event.resultCount, completedAt: event.occurredAt })
          break
        }
        case 'tool.failed': {
          const run = this.toolRuns[event.toolCallId]
          if (run?.toolName === event.toolName) Object.assign(run, { status: 'FAILED', durationMs: event.durationMs, errorCode: event.errorCode, completedAt: event.occurredAt })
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
      if (this.terminal) clearAgentCheckpoint()
      else writeAgentCheckpoint({
        conversationId: this.activeConversationId,
        messageId: this.activeMessageId,
        lastSequence: this.lastSequence,
      })
    },
    abort() {
      const controller = this.abortController
      this.turnGeneration += 1
      this.abortController = null
      clearAgentCheckpoint()
      this.recoveryAttempted = true
      this.recovering = false
      this.busy = false
      this.interrupted = true
      this.terminal = true
      this.errorCode = null
      controller?.abort()
    },
    async send(conversationId: number, content: string): Promise<boolean> {
      this.beginTurn(conversationId)
      const controller = this.abortController
      const generation = this.turnGeneration
      try {
        const client = this.client()
        await client.streamMessage(conversationId, content, event => {
          if (this.turnGeneration !== generation || this.activeConversationId !== conversationId) return
          this.reduce(event)
        }, controller?.signal)
      } catch (failure) {
        if (this.turnGeneration !== generation) return false
        const error = failure as { code?: string, interrupted?: boolean, name?: string, status?: number | null }
        if (error.interrupted || error.code === 'REQUEST_ABORTED' || error.name === 'AbortError') {
          this.interrupted = true
          this.errorCode = null
        } else if (this.activeMessageId !== null && this.lastSequence >= 0 && error.status == null) {
          this.interrupted = true
          this.terminal = false
          this.errorCode = null
        } else {
          this.errorCode = error.code ?? 'STREAM_FAILED'
          this.terminal = true
        }
      } finally {
        if (this.turnGeneration === generation) {
          this.busy = false
          if (this.abortController === controller) this.abortController = null
        }
      }
      return this.turnGeneration === generation
    },
    async recoverInterrupted(): Promise<boolean> {
      if (this.recovering || this.recoveryAttempted || !this.interrupted || this.activeConversationId === null
        || this.activeMessageId === null || this.lastSequence < -1) return false
      const conversationId = this.activeConversationId
      const messageId = this.activeMessageId
      const after = this.lastSequence
      const generation = this.turnGeneration
      const controller = new AbortController()
      this.recoveryAttempted = true
      this.recovering = true
      this.busy = true
      this.abortController = controller
      this.errorCode = null
      let recoveryRejected = false
      const assistantCount = this.assistantMessages.length
      try {
        await this.client().replayEvents(conversationId, messageId, after, replayed => {
          if (this.turnGeneration !== generation || this.activeConversationId !== conversationId
            || this.activeMessageId !== messageId || this.abortController !== controller
            || controller.signal.aborted || recoveryRejected) return
          if (replayed.sequence <= this.lastSequence) return
          this.reduce(replayed)
          if (this.errorCode === 'SSE_SEQUENCE_GAP') {
            recoveryRejected = true
            clearAgentCheckpoint()
            controller.abort()
          }
        }, controller.signal)
        if (this.turnGeneration !== generation || this.activeConversationId !== conversationId) return false
        if (recoveryRejected) return false
        if (!this.terminal) {
          this.interrupted = true
          this.errorCode = 'RECOVERY_INCOMPLETE'
          this.recoveryAttempted = false
          return false
        }
        this.interrupted = false
        if (this.assistantMessages.length > assistantCount && this.assistantDraft) {
          this.messages.push({ id: -(Date.now() + 1), role: 'ASSISTANT', content: this.assistantDraft })
        }
        clearAgentCheckpoint()
        return true
      } catch (failure) {
        if (this.turnGeneration !== generation || this.activeConversationId !== conversationId) return false
        if (recoveryRejected) return false
        const error = failure as { status?: number, code?: string }
        this.interrupted = true
        if (error.status === 429 || error.code === 'RATE_LIMITED') {
          this.errorCode = 'RECOVERY_RATE_LIMITED'
          this.recoveryAttempted = false
        }
        else if (error.status === 401 || error.status === 404 || error.code === 'INVALID_LAST_SEQUENCE') {
          this.errorCode = 'RECOVERY_RESTART_REQUIRED'
          clearAgentCheckpoint()
        } else {
          this.errorCode = 'RECOVERY_FAILED'
          this.recoveryAttempted = false
        }
        return false
      } finally {
        if (this.turnGeneration === generation) {
          controller.abort()
          this.recovering = false
          this.busy = false
          if (this.abortController === controller) this.abortController = null
        }
      }
    },
    async sendActive(content: string, appendUser = true): Promise<boolean> {
      if (this.busy || this.activeConversationId === null) return false
      const normalized = content.trim()
      if (!normalized || normalized.length > 2000) return false
      if (appendUser) {
        this.messages.push({ id: -Date.now(), role: 'USER', content: normalized })
      }
      this.lastFailedContent = null
      const before = this.assistantMessages.length
      const generation = this.turnGeneration + 1
      const currentTurn = await this.send(this.activeConversationId, normalized)
      if (!currentTurn || this.turnGeneration !== generation) return false
      if (!this.errorCode && !this.interrupted && this.assistantMessages.length > before) {
        const answer = this.assistantMessages.at(-1)
        if (answer) this.messages.push({ id: -(Date.now() + 1), role: 'ASSISTANT', content: answer })
      } else if (this.errorCode) {
        this.lastFailedContent = normalized
      }
      return !this.errorCode && !this.interrupted
    },
    async retryFailed() {
      const content = this.lastFailedContent
      if (!content || this.busy) return false
      return await this.sendActive(content, false)
    },
    async confirmPendingAction(actionId: number, actionType?: import('../api/agent-types').AgentActionType) {
      const client = this.client()
      return actionType
        ? await client.confirmAction(actionId, actionType)
        : await client.confirmAction(actionId)
    },
    async cancelPendingAction(actionId: number, actionType?: import('../api/agent-types').AgentActionType) {
      const client = this.client()
      if (actionType) await client.cancelAction(actionId, actionType)
      else await client.cancelAction(actionId)
    },
  },
})

export function useConversationStore(client: AgentClient = defaultClient) {
  const store = internalUseConversationStore()
  clients.set(store, client)
  return store
}
