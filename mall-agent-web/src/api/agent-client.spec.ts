import { describe, expect, it, vi } from 'vitest'
import {
  AgentApiError,
  AgentProtocolError,
  authenticateAgentMember,
  clearAgentAccessToken,
  consumeAgentStream,
  createAgentClient,
} from './agent-client'
import { actionConfirmationSchema, type AgentSseEvent } from './agent-types'

const base = {
  traceId: 'trace-1', conversationId: 7, messageId: 9,
  occurredAt: '2026-08-09T01:02:03Z',
}

function bytesStream(chunks: Uint8Array[]): ReadableStream<Uint8Array> {
  return new ReadableStream({
    start(controller) { chunks.forEach(chunk => controller.enqueue(chunk)); controller.close() },
  })
}

function textStream(...chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder()
  return bytesStream(chunks.map(chunk => encoder.encode(chunk)))
}

function frame(type: string, sequence: number, data: object = {}) {
  return `id: ${sequence}\nevent: ${type}\ndata: ${JSON.stringify({ type, sequence, ...base, ...data })}\n\n`
}

describe('consumeAgentStream', () => {
  it('decodes fragmented multibyte UTF-8 and fragmented lines', async () => {
    const encoded = new TextEncoder().encode(frame('message.delta', 0, { delta: '推荐' }))
    const split = encoded.findIndex(byte => byte > 127) + 1
    const events: AgentSseEvent[] = []
    await consumeAgentStream(bytesStream([
      encoded.slice(0, 5), encoded.slice(5, split), encoded.slice(split, split + 1), encoded.slice(split + 1),
    ]), event => events.push(event))
    expect(events).toHaveLength(1)
    expect(events[0]).toMatchObject({ type: 'message.delta', sequence: 0, delta: '推荐' })
  })

  it('handles BOM, CRLF, comments, empty frames and multiline data', async () => {
    const json = JSON.stringify({ type: 'message.delta', sequence: 0, ...base, delta: '中\n文' })
    const split = json.indexOf('"delta"')
    const source = `\uFEFF: heartbeat\r\n\r\nid: 0\r\nevent: message.delta\r\ndata: ${json.slice(0, split)}\r\ndata: ${json.slice(split)}\r\n\r\n`
    const events: AgentSseEvent[] = []
    await consumeAgentStream(textStream(source), event => events.push(event))
    expect(events[0]).toMatchObject({ sequence: 0, delta: '中\n文' })
  })

  it('accepts one BOM directly before the first id but not on later protocol lines', async () => {
    const events: AgentSseEvent[] = []
    await consumeAgentStream(textStream(`\uFEFF${frame('message.delta', 0, { delta: '好' })}`), event => events.push(event))
    expect(events).toHaveLength(1)
    await expect(consumeAgentStream(textStream(`id: 0\n\uFEFFevent: message.delta\ndata: ${JSON.stringify({ type: 'message.delta', sequence: 0, ...base, delta: '坏' })}\n\n`), () => undefined))
      .rejects.toMatchObject({ code: 'INCOMPLETE_SSE_FRAME' })
  })

  it('flushes a final complete frame at EOF without a blank separator', async () => {
    const events: AgentSseEvent[] = []
    const final = frame('message.completed', 2, { status: 'COMPLETED', latencyMs: 4, usage: { inputCount: 1, outputCount: 2, totalCount: 3, cachedCount: 0 } }).trimEnd()
    await consumeAgentStream(textStream(final), event => events.push(event))
    expect(events).toHaveLength(1)
    expect(events[0]?.type).toBe('message.completed')
  })

  it.each([
    ['event mismatch', `id: 0\nevent: message.started\ndata: ${JSON.stringify({ type: 'message.delta', sequence: 0, ...base, delta: 'x' })}\n\n`],
    ['id mismatch', `id: 1\nevent: message.delta\ndata: ${JSON.stringify({ type: 'message.delta', sequence: 0, ...base, delta: 'x' })}\n\n`],
    ['unknown type', `id: 0\nevent: model.reasoning\ndata: ${JSON.stringify({ type: 'model.reasoning', sequence: 0, ...base })}\n\n`],
    ['malformed json', 'id: 0\nevent: message.delta\ndata: {no}\n\n'],
    ['unsafe integer', `id: 0\nevent: message.delta\ndata: ${JSON.stringify({ type: 'message.delta', sequence: 0, ...base, conversationId: 9007199254740992, delta: 'x' })}\n\n`],
    ['identity field', `id: 0\nevent: message.delta\ndata: ${JSON.stringify({ type: 'message.delta', sequence: 0, ...base, memberId: 1, delta: 'x' })}\n\n`],
  ])('rejects %s', async (_name, source) => {
    await expect(consumeAgentStream(textStream(source), () => undefined)).rejects.toBeInstanceOf(AgentProtocolError)
  })

  it('rejects an oversized unterminated frame', async () => {
    await expect(consumeAgentStream(textStream(`data: ${'x'.repeat(257)}`), () => undefined, { maxBufferBytes: 256 }))
      .rejects.toMatchObject({ code: 'SSE_BUFFER_LIMIT' })
  })

  it.each(['parse', 'callback', 'read'] as const)('cancels the reader after a %s failure without replacing the original error', async kind => {
    const cancel = vi.fn(async () => undefined)
    const releaseLock = vi.fn()
    const original = new Error(`${kind}-original`)
    let reads = 0
    const source = kind === 'read'
      ? {
          getReader: () => ({
            read: vi.fn(async () => { throw original }), cancel, releaseLock,
          }),
        } as never
      : {
          getReader: () => ({
            read: vi.fn(async () => reads++ === 0
              ? { done: false, value: new TextEncoder().encode(kind === 'parse' ? 'id: 0\nevent: message.delta\ndata: {bad}\n\n' : frame('message.delta', 0, { delta: 'x' })) }
              : { done: true, value: undefined }),
            cancel,
            releaseLock,
          }),
        } as never
    const result = consumeAgentStream(source, () => { if (kind === 'callback') throw original }).catch(error => error)
    const error = await result
    if (kind === 'parse') expect(error).toMatchObject({ code: 'MALFORMED_EVENT_JSON' })
    else expect(error).toBe(original)
    expect(cancel).toHaveBeenCalledOnce()
    expect(cancel).toHaveBeenCalledWith('agent-stream-failed')
    expect(releaseLock).toHaveBeenCalledOnce()
  })

  it('does not cancel a normally completed reader', async () => {
    const cancel = vi.fn(async () => undefined)
    const stream = new ReadableStream<Uint8Array>({
      start(controller) { controller.enqueue(new TextEncoder().encode(frame('message.delta', 0, { delta: 'ok' }))); controller.close() },
      cancel,
    })
    await consumeAgentStream(stream, () => undefined)
    expect(cancel).not.toHaveBeenCalled()
  })

  it('rejects invalid UTF-8, incomplete frames and invalid configuration', async () => {
    await expect(consumeAgentStream(bytesStream([new Uint8Array([0xc3, 0x28])]), () => undefined))
      .rejects.toMatchObject({ code: 'INVALID_UTF8' })
    await expect(consumeAgentStream(textStream('event: message.delta\n'), () => undefined))
      .rejects.toMatchObject({ code: 'INCOMPLETE_SSE_FRAME' })
    await expect(consumeAgentStream(textStream(''), () => undefined, { maxBufferBytes: 1 }))
      .rejects.toMatchObject({ code: 'INVALID_BUFFER_LIMIT' })
  })
})

describe('agent API client', () => {
  it('authenticates against Portal and keeps the returned bearer token in memory only', async () => {
    localStorage.clear()
    sessionStorage.clear()
    const loginFetch = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json({
      code: 200, message: 'success', data: { token: 'signed.jwt-token', tokenHead: 'Bearer ' },
    }))

    await authenticateAgentMember('member', 'secret', { fetch: loginFetch })

    const [url, init] = loginFetch.mock.calls[0]!
    expect(url).toBe('/sso/login')
    expect(init).toMatchObject({ method: 'POST', credentials: 'include' })
    expect(new Headers(init?.headers).get('Content-Type')).toBe('application/x-www-form-urlencoded;charset=UTF-8')
    expect(String(init?.body)).toBe('username=member&password=secret')
    expect(localStorage.length).toBe(0)
    expect(sessionStorage.length).toBe(0)

    const apiFetch = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json({ code: 200, message: 'success', data: { items: [], page: 0, size: 20, hasNext: false } }))
    await createAgentClient({ fetch: apiFetch }).listConversations()
    expect(new Headers(apiFetch.mock.calls[0]?.[1]?.headers).get('Authorization')).toBe('Bearer signed.jwt-token')
    clearAgentAccessToken()
  })

  it('injects the current bearer credential into REST, live SSE and replay requests', async () => {
    let accessToken = 'first-token'
    const queue = [
      Response.json({ code: 200, message: 'success', data: { items: [], page: 0, size: 20, hasNext: false } }),
      new Response(frame('message.started', 0, { status: 'STARTED' }), { status: 200, headers: { 'Content-Type': 'text/event-stream' } }),
      new Response(frame('message.completed', 1, { status: 'COMPLETED', latencyMs: 1, usage: null }), { status: 200, headers: { 'Content-Type': 'text/event-stream' } }),
    ]
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => queue.shift()!)
    const client = createAgentClient({ fetch: fetcher, accessToken: () => accessToken })

    await client.listConversations()
    accessToken = 'rotated-token'
    await client.streamMessage(7, '帮我选', () => undefined)
    await client.replayEvents(7, 9, 0, () => undefined)

    expect(fetcher.mock.calls.map(([, init]) => new Headers(init?.headers).get('Authorization')))
      .toEqual(['Bearer first-token', 'Bearer rotated-token', 'Bearer rotated-token'])
  })

  it('accepts the storefront full bearer credential without duplicating its scheme', async () => {
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json({
      code: 200, message: 'success', data: { items: [], page: 0, size: 20, hasNext: false },
    }))
    const client = createAgentClient({ fetch: fetcher, accessToken: () => 'Bearer signed.jwt-token' })

    await client.listConversations()

    expect(new Headers(fetcher.mock.calls[0]?.[1]?.headers).get('Authorization'))
      .toBe('Bearer signed.jwt-token')
  })

  it('POSTs streaming messages with cookies and no client identity', async () => {
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => new Response(
      textStream(frame('message.started', 0, { status: 'STARTED' })),
      { status: 200, headers: { 'Content-Type': 'text/event-stream;charset=UTF-8' } },
    ))
    const events: AgentSseEvent[] = []
    await createAgentClient({ fetch: fetcher }).streamMessage(7, '帮我选', event => events.push(event))
    const [url, init] = fetcher.mock.calls[0]!
    expect(url).toBe('/agent/conversations/7/messages')
    expect(init).toMatchObject({ method: 'POST', credentials: 'include' })
    expect(new Headers(init?.headers).get('Accept')).toBe('text/event-stream')
    expect(JSON.parse(String(init?.body))).toEqual({ content: '帮我选' })
    expect(String(init?.body)).not.toMatch(/member|user|token|key/i)
    expect(events).toHaveLength(1)
  })

  it('replays an ordered fragmented suffix with GET, cookies and an exact Last-Event-ID', async () => {
    const source = frame('message.delta', 5, { delta: '续' })
      + frame('message.completed', 6, { status: 'COMPLETED', latencyMs: 20, usage: null })
    const encoded = new TextEncoder().encode(source)
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => new Response(
      bytesStream([encoded.slice(0, 17), encoded.slice(17, 53), encoded.slice(53)]),
      { status: 200, headers: { 'Content-Type': 'text/event-stream; charset=UTF-8' } },
    ))
    const events: AgentSseEvent[] = []

    await createAgentClient({ fetch: fetcher }).replayEvents(7, 9, 4, event => events.push(event))

    const [url, init] = fetcher.mock.calls[0]!
    expect(url).toBe('/agent/conversations/7/messages/9/events')
    expect(init).toMatchObject({ method: 'GET', credentials: 'include' })
    const headers = new Headers(init?.headers)
    expect(headers.get('Accept')).toBe('text/event-stream')
    expect(headers.get('Last-Event-ID')).toBe('4')
    expect(init?.body).toBeUndefined()
    expect(events.map(event => event.sequence)).toEqual([5, 6])
  })

  it('replays an interrupted response from the beginning when no local prefix exists', async () => {
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => new Response(
      frame('message.delta', 0, { delta: '完整前缀' }),
      { status: 200, headers: { 'Content-Type': 'text/event-stream' } },
    ))

    await createAgentClient({ fetch: fetcher }).replayEvents(7, 9, -1, () => undefined)

    const headers = new Headers(fetcher.mock.calls[0]?.[1]?.headers)
    expect(headers.has('Last-Event-ID')).toBe(false)
  })

  it.each([
    [0, 1, -1],
    [1, 0, 0],
    [1, 1, -2],
    [1, 1, Number.MAX_SAFE_INTEGER + 1],
  ])('rejects invalid replay coordinates before fetch (%s, %s, %s)', async (conversationId, messageId, sequence) => {
    const fetcher = vi.fn()
    const client = createAgentClient({ fetch: fetcher })
    await expect(client.replayEvents(conversationId, messageId, sequence, () => undefined))
      .rejects.toMatchObject({ code: sequence < -1 || sequence > Number.MAX_SAFE_INTEGER ? 'INVALID_LAST_SEQUENCE' : 'INVALID_RESOURCE_ID' })
    expect(fetcher).not.toHaveBeenCalled()
  })

  it.each([401, 404, 429])('normalizes replay HTTP %s without exposing server messages', async status => {
    const fetcher = vi.fn(async () => Response.json(
      { code: status === 429 ? 'RATE_LIMITED' : 'RESOURCE_HIDDEN', message: 'raw sensitive details', traceId: `trace-${status}` },
      { status },
    ))
    await expect(createAgentClient({ fetch: fetcher }).replayEvents(7, 9, 2, () => undefined))
      .rejects.toMatchObject({ status, traceId: `trace-${status}` })
  })

  it.each([
    ['non-SSE', new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } }), 'INVALID_CONTENT_TYPE'],
    ['prefix collision', new Response(frame('message.started', 0, { status: 'STARTED' }), { status: 200, headers: { 'Content-Type': 'text/event-streaming' } }), 'INVALID_CONTENT_TYPE'],
    ['missing body', new Response(null, { status: 200, headers: { 'Content-Type': 'text/event-stream' } }), 'MISSING_RESPONSE_BODY'],
  ])('rejects %s successful responses', async (_name, response, code) => {
    const client = createAgentClient({ fetch: vi.fn(async () => response) })
    await expect(client.streamMessage(1, 'x', () => undefined)).rejects.toMatchObject({ code })
  })

  it.each(['text/event-stream; charset=utf-8', 'TEXT/EVENT-STREAM ; CHARSET=UTF-8'])('accepts an exact SSE media type with parameters: %s', async contentType => {
    const client = createAgentClient({ fetch: vi.fn(async () => new Response(
      frame('message.started', 0, { status: 'STARTED' }), { status: 200, headers: { 'Content-Type': contentType } },
    )) })
    await expect(client.streamMessage(1, 'x', () => undefined)).resolves.toBeUndefined()
  })

  it('returns stable HTTP errors without leaking untrusted response content', async () => {
    const secret = `Bearer ${['sensitive', 'fixture'].join('-')}`
    const response = new Response(JSON.stringify({ code: 'RATE_LIMITED', message: secret, traceId: 'trace-safe' }), {
      status: 429, headers: { 'Content-Type': 'application/json' },
    })
    const client = createAgentClient({ fetch: vi.fn(async () => response) })
    const error = await client.streamMessage(1, 'x', () => undefined).catch(value => value)
    expect(error).toBeInstanceOf(AgentApiError)
    expect(error).toMatchObject({ status: 429, code: 'RATE_LIMITED', traceId: 'trace-safe' })
    expect(String(error)).not.toContain(secret)
  })

  it('normalizes CommonResult and malformed HTTP errors without exposing messages', async () => {
    const common = createAgentClient({ fetch: vi.fn(async () => Response.json(
      { code: 401, message: 'internal details', data: null }, { status: 401 },
    )) })
    await expect(common.getConversation(1)).rejects.toMatchObject({ code: 'COMMON_401', status: 401 })
    const malformed = createAgentClient({ fetch: vi.fn(async () => new Response('<html>oops</html>', { status: 502 })) })
    await expect(malformed.getConversation(1)).rejects.toMatchObject({ code: 'HTTP_REQUEST_FAILED', status: 502 })
  })

  it('normalizes aborts as a stable interrupted error', async () => {
    const fetcher = vi.fn(async () => { throw new DOMException('stopped', 'AbortError') })
    await expect(createAgentClient({ fetch: fetcher }).streamMessage(1, 'x', () => undefined))
      .rejects.toMatchObject({ code: 'REQUEST_ABORTED', interrupted: true })
  })

  it('provides typed REST create/list/detail/delete/confirm/cancel calls', async () => {
    const now = '2026-08-09T01:02:03Z'
    const queue = [
      { code: 200, message: 'success', data: { id: 1, title: 'T', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: now, createdAt: now, updatedAt: now } },
      { code: 200, message: 'success', data: { items: [], page: 0, size: 20, hasNext: false } },
      { code: 200, message: 'success', data: { id: 1, title: 'T', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: now, createdAt: now, updatedAt: now, messages: [] } },
      { code: 200, message: 'success', data: null },
      { code: 200, message: 'success', data: { actionId: 5, cartItemId: 8, quantity: 1, replayed: false } },
      { code: 200, message: 'success', data: null },
    ]
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json(queue.shift()))
    const client = createAgentClient({ fetch: fetcher })
    await expect(client.createConversation('T')).resolves.toMatchObject({ id: 1 })
    await expect(client.listConversations()).resolves.toMatchObject({ page: 0 })
    await expect(client.getConversation(1)).resolves.toMatchObject({ messages: [] })
    await expect(client.deleteConversation(1)).resolves.toBeUndefined()
    await expect(client.confirmAction(5)).resolves.toMatchObject({ actionId: 5 })
    await expect(client.cancelAction(5)).resolves.toBeUndefined()
    expect(fetcher.mock.calls.map(([url]) => url)).toEqual([
      '/agent/conversations', '/agent/conversations?page=0&size=20', '/agent/conversations/1',
      '/agent/conversations/1', '/agent/actions/5/confirm', '/agent/actions/5/cancel',
    ])
  })

  it('loads the authoritative current pending action instead of trusting message history', async () => {
    const expiresAt = '2026-08-09T02:02:03Z'
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json({
      code: 200, message: 'success', data: {
        pendingActionId: 9, productId: 101, skuId: 202, quantity: 1,
        actionType: 'ADD_TO_CART', status: 'PENDING', expiresAt,
      },
    }))

    await expect(createAgentClient({ fetch: fetcher }).getPendingAction(7))
      .resolves.toMatchObject({ pendingActionId: 9, productId: 101 })
    expect(fetcher.mock.calls[0]?.[0]).toBe('/agent/actions/pending?conversationId=7')
  })

  it('routes order and human-service confirmations to the enterprise action boundary', async () => {
    const queue = [
      { code: 200, message: 'success', data: { actionId: 15, actionType: 'CREATE_ORDER', status: 'EXECUTED', resultType: 'CHECKOUT', resultId: 88, replayed: false } },
      { code: 200, message: 'success', data: null },
    ]
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json(queue.shift()))
    const client = createAgentClient({ fetch: fetcher })

    await expect(client.confirmAction(15, 'CREATE_ORDER')).resolves.toMatchObject({ resultId: 88 })
    await expect(client.cancelAction(16, 'HUMAN_HANDOFF')).resolves.toBeUndefined()

    expect(fetcher.mock.calls.map(([url]) => url)).toEqual([
      '/enterprise/agent/actions/15/confirm', '/enterprise/agent/actions/16/cancel',
    ])
  })

  it('falls back to an enterprise pending action when no cart action exists', async () => {
    const expiresAt = '2026-08-09T02:02:03Z'
    const queue = [
      { code: 200, message: 'success', data: null },
      { code: 200, message: 'success', data: {
        pendingActionId: 19, actionType: 'HUMAN_HANDOFF', status: 'PENDING', expiresAt,
      } },
    ]
    const fetcher = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) => Response.json(queue.shift()))

    await expect(createAgentClient({ fetch: fetcher }).getPendingAction(7))
      .resolves.toMatchObject({ pendingActionId: 19, actionType: 'HUMAN_HANDOFF' })
    expect(fetcher.mock.calls.map(([url]) => url)).toEqual([
      '/agent/actions/pending?conversationId=7',
      '/enterprise/agent/actions/pending?conversationId=7',
    ])
  })

  it('rejects unsafe ids, pagination and malformed REST envelopes before use', async () => {
    const fetcher = vi.fn(async (_input: RequestInfo | URL) => Response.json({ nope: true }))
    const client = createAgentClient({ fetch: fetcher })
    await expect(client.getConversation(Number.MAX_SAFE_INTEGER + 1)).rejects.toMatchObject({ code: 'INVALID_RESOURCE_ID' })
    await expect(client.listConversations(-1, 100)).rejects.toMatchObject({ code: 'INVALID_PAGINATION' })
    await expect(client.createConversation('x')).rejects.toMatchObject({ code: 'INVALID_REST_RESPONSE' })
    expect(fetcher).toHaveBeenCalledTimes(1)
  })

  it('recognizes an authentication error carried inside a successful HTTP response', async () => {
    const fetcher = vi.fn(async () => Response.json({ code: 401, message: 'not logged in', data: null }))

    await expect(createAgentClient({ fetch: fetcher }).listConversations())
      .rejects.toMatchObject({ code: 'COMMON_401', status: 401 })
  })

  it('normalizes network failures', async () => {
    const client = createAgentClient({ fetch: vi.fn(async () => { throw new TypeError('offline') }) })
    await expect(client.getConversation(1)).rejects.toMatchObject({ code: 'NETWORK_ERROR' })
  })

  it('validates create and message bodies before fetch', async () => {
    const fetcher = vi.fn()
    const client = createAgentClient({ fetch: fetcher })
    await expect(client.createConversation('   ')).rejects.toMatchObject({ code: 'INVALID_CREATE_CONVERSATION' })
    await expect(client.streamMessage(1, ' '.repeat(2001), () => undefined)).rejects.toMatchObject({ code: 'INVALID_MESSAGE_CONTENT' })
    expect(fetcher).not.toHaveBeenCalled()
  })

  it('allows quantity zero only for replayed action confirmations', () => {
    expect(actionConfirmationSchema.safeParse({ actionId: 1, cartItemId: 2, quantity: 0, replayed: true }).success).toBe(true)
    expect(actionConfirmationSchema.safeParse({ actionId: 1, cartItemId: 2, quantity: 1, replayed: false }).success).toBe(true)
    expect(actionConfirmationSchema.safeParse({ actionId: 1, cartItemId: 2, quantity: 0, replayed: false }).success).toBe(false)
  })
})
