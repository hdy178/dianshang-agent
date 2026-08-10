import { z } from 'zod'
import {
  actionConfirmationSchema,
  agentErrorEnvelopeSchema,
  agentSseEventSchema,
  commonErrorEnvelopeSchema,
  commonSuccessEnvelope,
  conversationDetailSchema,
  conversationPageSchema,
  conversationSummarySchema,
  createConversationRequestSchema,
  pendingCartActionSchema,
  positiveIdSchema,
  sendMessageRequestSchema,
  type ActionConfirmation,
  type AgentSseEvent,
  type ConversationDetail,
  type ConversationPage,
  type ConversationSummary,
  type AgentActionType,
  type PendingCartAction,
} from './agent-types'

const DEFAULT_MAX_SSE_BUFFER_BYTES = 1_048_576
const MAX_ERROR_BODY_BYTES = 65_536
export const AGENT_AUTH_REQUIRED_EVENT = 'mall:agent:authentication-required'
type Fetch = typeof globalThis.fetch
let defaultAccessToken: string | null = null

function storefrontAccessToken(): string | null {
  if (typeof window === 'undefined') return null
  try {
    return window.localStorage.getItem('token') ?? window.sessionStorage.getItem('token')
  } catch {
    return null
  }
}

export function hasAgentSessionCredential(): boolean {
  const rawToken = (defaultAccessToken ?? storefrontAccessToken())?.trim()
  if (!rawToken) return false
  const token = /^Bearer\s+([A-Za-z0-9._~-]+)$/u.exec(rawToken)?.[1] ?? rawToken
  return /^[A-Za-z0-9._~-]+$/u.test(token)
}

const memberTokenSchema = z.object({
  token: z.string().min(1).max(4096).regex(/^[A-Za-z0-9._~-]+$/u),
  tokenHead: z.literal('Bearer '),
}).strict()

export class AgentProtocolError extends Error {
  constructor(public readonly code: string) {
    super(`Agent stream protocol error: ${code}`)
    this.name = 'AgentProtocolError'
  }
}

export class AgentApiError extends Error {
  readonly interrupted: boolean
  constructor(
    public readonly code: string,
    public readonly status: number | null = null,
    public readonly traceId: string | null = null,
    interrupted = false,
  ) {
    super(`Agent request failed: ${code}`)
    this.name = 'AgentApiError'
    this.interrupted = interrupted
  }
}

export interface ConsumeAgentStreamOptions { maxBufferBytes?: number }

interface SseFrame {
  id?: string
  event?: string
  data: string[]
  hasFields: boolean
  bytes: number
}

function newFrame(): SseFrame { return { data: [], hasFields: false, bytes: 0 } }

export async function consumeAgentStream(
  stream: ReadableStream<Uint8Array>,
  onEvent: (event: AgentSseEvent) => void,
  options: ConsumeAgentStreamOptions = {},
): Promise<void> {
  const limit = options.maxBufferBytes ?? DEFAULT_MAX_SSE_BUFFER_BYTES
  if (!Number.isSafeInteger(limit) || limit < 256) throw new AgentProtocolError('INVALID_BUFFER_LIMIT')
  const reader = stream.getReader()
  const decoder = new TextDecoder('utf-8', { fatal: true, ignoreBOM: true })
  const encoder = new TextEncoder()
  let pending = ''
  let frame = newFrame()
  let firstLine = true
  let originalFailure: unknown

  const enforceLimit = () => {
    if (frame.bytes + encoder.encode(pending).byteLength > limit) {
      throw new AgentProtocolError('SSE_BUFFER_LIMIT')
    }
  }
  const dispatch = () => {
    if (!frame.hasFields) { frame = newFrame(); return }
    if (frame.id === undefined || frame.event === undefined || frame.data.length === 0) {
      throw new AgentProtocolError('INCOMPLETE_SSE_FRAME')
    }
    if (!/^(0|[1-9]\d*)$/u.test(frame.id)) throw new AgentProtocolError('INVALID_EVENT_ID')
    const id = Number(frame.id)
    if (!Number.isSafeInteger(id)) throw new AgentProtocolError('INVALID_EVENT_ID')
    let json: unknown
    try { json = JSON.parse(frame.data.join('\n')) }
    catch { throw new AgentProtocolError('MALFORMED_EVENT_JSON') }
    const parsed = agentSseEventSchema.safeParse(json)
    if (!parsed.success) throw new AgentProtocolError('INVALID_EVENT_DATA')
    if (parsed.data.type !== frame.event) throw new AgentProtocolError('EVENT_TYPE_MISMATCH')
    if (parsed.data.sequence !== id) throw new AgentProtocolError('EVENT_ID_MISMATCH')
    onEvent(parsed.data)
    frame = newFrame()
  }
  const consumeLine = (rawLine: string) => {
    let line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine
    if (firstLine) {
      firstLine = false
      if (line.startsWith('\uFEFF')) line = line.slice(1)
    }
    frame.bytes += encoder.encode(rawLine).byteLength + 1
    if (frame.bytes > limit) throw new AgentProtocolError('SSE_BUFFER_LIMIT')
    if (line === '') { dispatch(); return }
    if (line.startsWith(':')) return
    const separator = line.indexOf(':')
    const field = separator < 0 ? line : line.slice(0, separator)
    let value = separator < 0 ? '' : line.slice(separator + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'id') { frame.id = value; frame.hasFields = true }
    else if (field === 'event') { frame.event = value; frame.hasFields = true }
    else if (field === 'data') { frame.data.push(value); frame.hasFields = true }
  }

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      try { pending += decoder.decode(value, { stream: true }) }
      catch { throw new AgentProtocolError('INVALID_UTF8') }
      let newline = pending.indexOf('\n')
      while (newline >= 0) {
        const line = pending.slice(0, newline)
        pending = pending.slice(newline + 1)
        consumeLine(line)
        newline = pending.indexOf('\n')
      }
      enforceLimit()
    }
    try { pending += decoder.decode() }
    catch { throw new AgentProtocolError('INVALID_UTF8') }
    if (pending.length > 0) { consumeLine(pending); pending = '' }
    if (frame.hasFields) dispatch()
  } catch (error) {
    originalFailure = error
    try { await reader.cancel('agent-stream-failed') }
    catch { /* Cancellation is cleanup; preserve the parser/callback/read failure. */ }
    throw error
  } finally {
    try { reader.releaseLock() }
    catch (releaseFailure) {
      if (originalFailure === undefined) throw releaseFailure
    }
  }
}

async function limitedText(response: Response): Promise<string> {
  if (!response.body) return ''
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let size = 0
  let text = ''
  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      size += value.byteLength
      if (size > MAX_ERROR_BODY_BYTES) return ''
      text += decoder.decode(value, { stream: true })
    }
    return text + decoder.decode()
  } finally {
    if (size > MAX_ERROR_BODY_BYTES) await reader.cancel().catch(() => undefined)
    reader.releaseLock()
  }
}

async function httpError(response: Response): Promise<AgentApiError> {
  let body: unknown
  try { body = JSON.parse(await limitedText(response)) }
  catch { body = null }
  const parsed = agentErrorEnvelopeSchema.safeParse(body)
  if (parsed.success) return new AgentApiError(parsed.data.code, response.status, parsed.data.traceId)
  const common = commonErrorEnvelopeSchema.safeParse(body)
  return common.success
    ? new AgentApiError(`COMMON_${common.data.code}`, response.status)
    : new AgentApiError('HTTP_REQUEST_FAILED', response.status)
}

function normalizeFailure(error: unknown): never {
  if (error instanceof AgentApiError) {
    if (error.status === 401 || error.status === 403) {
      clearAgentAccessToken()
      if (typeof window !== 'undefined') window.dispatchEvent(new CustomEvent(AGENT_AUTH_REQUIRED_EVENT))
    }
    throw error
  }
  if (error instanceof AgentProtocolError) throw error
  if (error instanceof DOMException && error.name === 'AbortError') {
    throw new AgentApiError('REQUEST_ABORTED', null, null, true)
  }
  if (error instanceof Error && error.name === 'AbortError') {
    throw new AgentApiError('REQUEST_ABORTED', null, null, true)
  }
  throw new AgentApiError('NETWORK_ERROR')
}

function id(value: number): number {
  const result = positiveIdSchema.safeParse(value)
  if (!result.success) throw new AgentApiError('INVALID_RESOURCE_ID')
  return result.data
}

function jsonHeaders(accept = 'application/json') {
  return { 'Content-Type': 'application/json', Accept: accept }
}

async function parseSuccess<T>(response: Response, schema: z.ZodType<T>): Promise<T> {
  if (!response.ok) throw await httpError(response)
  let body: unknown
  try { body = await response.json() }
  catch { throw new AgentProtocolError('MALFORMED_REST_JSON') }
  const parsed = commonSuccessEnvelope(schema).safeParse(body)
  if (!parsed.success) {
    const commonError = commonErrorEnvelopeSchema.safeParse(body)
    if (commonError.success && commonError.data.code !== 200) {
      const businessStatus = commonError.data.code >= 400 && commonError.data.code <= 599
        ? commonError.data.code
        : response.status
      throw new AgentApiError(`COMMON_${commonError.data.code}`, businessStatus)
    }
    throw new AgentProtocolError('INVALID_REST_RESPONSE')
  }
  return parsed.data.data
}

export interface AgentClient {
  createConversation(title: string): Promise<ConversationSummary>
  listConversations(page?: number, size?: number): Promise<ConversationPage>
  getConversation(conversationId: number): Promise<ConversationDetail>
  deleteConversation(conversationId: number): Promise<void>
  confirmAction(actionId: number, actionType?: AgentActionType): Promise<ActionConfirmation>
  cancelAction(actionId: number, actionType?: AgentActionType): Promise<void>
  getPendingAction(conversationId: number): Promise<PendingCartAction | null>
  streamMessage(conversationId: number, content: string, onEvent: (event: AgentSseEvent) => void, signal?: AbortSignal): Promise<void>
  replayEvents(conversationId: number, messageId: number, lastSequence: number, onEvent: (event: AgentSseEvent) => void, signal?: AbortSignal): Promise<void>
}

export function clearAgentAccessToken(): void {
  defaultAccessToken = null
}

export async function authenticateAgentMember(
  username: string,
  password: string,
  options: { fetch?: Fetch } = {},
): Promise<void> {
  const normalizedUsername = username.trim()
  if (!normalizedUsername || normalizedUsername.length > 64 || !password || password.length > 128) {
    throw new AgentApiError('INVALID_CREDENTIALS')
  }
  const body = new URLSearchParams({ username: normalizedUsername, password })
  try {
    const fetcher = options.fetch ?? globalThis.fetch.bind(globalThis)
    const response = await fetcher('/sso/login', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8', Accept: 'application/json' },
      body: body.toString(),
    })
    defaultAccessToken = (await parseSuccess(response, memberTokenSchema)).token
  } catch (error) {
    defaultAccessToken = null
    normalizeFailure(error)
  }
}

export function createAgentClient(options: { fetch?: Fetch, accessToken?: () => string | null | undefined } = {}): AgentClient {
  const fetcher = options.fetch ?? globalThis.fetch.bind(globalThis)
  const accessToken = options.accessToken ?? (() => defaultAccessToken ?? storefrontAccessToken())
  const authorizedHeaders = (headers: HeadersInit): Headers => {
    const result = new Headers(headers)
    const rawToken = accessToken()?.trim()
    if (rawToken) {
      const token = /^Bearer\s+([A-Za-z0-9._~-]+)$/u.exec(rawToken)?.[1] ?? rawToken
      if (!/^[A-Za-z0-9._~-]+$/u.test(token)) throw new AgentApiError('INVALID_ACCESS_TOKEN')
      result.set('Authorization', `Bearer ${token}`)
    }
    return result
  }
  const request = async <T>(url: string, init: RequestInit, schema: z.ZodType<T>): Promise<T> => {
    try {
      const response = await fetcher(url, { credentials: 'include', ...init, headers: authorizedHeaders(init.headers ?? {}) })
      return await parseSuccess(response, schema)
    } catch (error) { return normalizeFailure(error) }
  }
  return {
    createConversation(title) {
      const input = createConversationRequestSchema.safeParse({ title })
      if (!input.success) return Promise.reject(new AgentApiError('INVALID_CREATE_CONVERSATION'))
      return request('/agent/conversations', {
        method: 'POST', headers: jsonHeaders(), body: JSON.stringify(input.data),
      }, conversationSummarySchema)
    },
    listConversations(page = 0, size = 20) {
      if (!Number.isSafeInteger(page) || page < 0 || !Number.isSafeInteger(size) || size < 1 || size > 50) {
        return Promise.reject(new AgentApiError('INVALID_PAGINATION'))
      }
      return request(`/agent/conversations?page=${page}&size=${size}`, { method: 'GET', headers: { Accept: 'application/json' } }, conversationPageSchema)
    },
    async getConversation(conversationId) {
      return await request(`/agent/conversations/${id(conversationId)}`, { method: 'GET', headers: { Accept: 'application/json' } }, conversationDetailSchema)
    },
    async deleteConversation(conversationId) {
      await request(`/agent/conversations/${id(conversationId)}`, { method: 'DELETE', headers: { Accept: 'application/json' } }, z.null())
    },
    async confirmAction(actionId, actionType = 'ADD_TO_CART') {
      const endpoint = actionType === 'ADD_TO_CART' ? '/agent/actions' : '/enterprise/agent/actions'
      return await request(`${endpoint}/${id(actionId)}/confirm`, { method: 'POST', headers: jsonHeaders(), body: '{}' }, actionConfirmationSchema)
    },
    async cancelAction(actionId, actionType = 'ADD_TO_CART') {
      const endpoint = actionType === 'ADD_TO_CART' ? '/agent/actions' : '/enterprise/agent/actions'
      await request(`${endpoint}/${id(actionId)}/cancel`, { method: 'POST', headers: jsonHeaders(), body: '{}' }, z.null())
    },
    async getPendingAction(conversationId) {
      const conversation = id(conversationId)
      const pending = await request(`/agent/actions/pending?conversationId=${conversation}`,
        { method: 'GET', headers: { Accept: 'application/json' } }, pendingCartActionSchema.nullable())
      if (pending) return pending
      return await request(`/enterprise/agent/actions/pending?conversationId=${conversation}`,
        { method: 'GET', headers: { Accept: 'application/json' } }, pendingCartActionSchema.nullable())
    },
    async streamMessage(conversationId, content, onEvent, signal) {
      try {
        const input = sendMessageRequestSchema.safeParse({ content })
        if (!input.success) throw new AgentApiError('INVALID_MESSAGE_CONTENT')
        const response = await fetcher(`/agent/conversations/${id(conversationId)}/messages`, {
          method: 'POST', credentials: 'include', headers: authorizedHeaders(jsonHeaders('text/event-stream')),
          body: JSON.stringify(input.data), ...(signal ? { signal } : {}),
        })
        if (!response.ok) throw await httpError(response)
        const mediaType = response.headers.get('Content-Type')?.split(';', 1)[0]?.trim().toLowerCase()
        if (mediaType !== 'text/event-stream') throw new AgentProtocolError('INVALID_CONTENT_TYPE')
        if (!response.body) throw new AgentProtocolError('MISSING_RESPONSE_BODY')
        await consumeAgentStream(response.body, onEvent)
      } catch (error) { normalizeFailure(error) }
    },
    async replayEvents(conversationId, messageId, lastSequence, onEvent, signal) {
      try {
        if (!Number.isSafeInteger(lastSequence) || lastSequence < -1) {
          throw new AgentApiError('INVALID_LAST_SEQUENCE')
        }
        const replayHeaders = authorizedHeaders({ Accept: 'text/event-stream' })
        if (lastSequence >= 0) replayHeaders.set('Last-Event-ID', String(lastSequence))
        const response = await fetcher(`/agent/conversations/${id(conversationId)}/messages/${id(messageId)}/events`, {
          method: 'GET', credentials: 'include',
          headers: replayHeaders,
          ...(signal ? { signal } : {}),
        })
        if (!response.ok) throw await httpError(response)
        const mediaType = response.headers.get('Content-Type')?.split(';', 1)[0]?.trim().toLowerCase()
        if (mediaType !== 'text/event-stream') throw new AgentProtocolError('INVALID_CONTENT_TYPE')
        if (!response.body) throw new AgentProtocolError('MISSING_RESPONSE_BODY')
        await consumeAgentStream(response.body, onEvent)
      } catch (error) { normalizeFailure(error) }
    },
  }
}

const defaultClient = createAgentClient()
export const streamMessage = defaultClient.streamMessage
export const confirmAction = defaultClient.confirmAction
export const cancelAction = defaultClient.cancelAction
