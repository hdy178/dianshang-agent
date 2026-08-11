import { expect, type Page, type Request, type Route } from '@playwright/test'

const occurredAt = '2026-08-09T01:02:03Z'
const expiresAt = '2099-08-09T02:02:03Z'

export type AgentRouteScenario = 'main' | 'disconnect' | 'expired' | 'cancel' | 'rate-limited' | 'replayed' | 'portfolio'

export interface AgentRequestRecord {
  method: string
  pathname: string
  headers: Record<string, string>
  body: string | null
}

export interface AgentRouteFixture {
  requests: AgentRequestRecord[]
  actionCalls(kind: 'confirm' | 'cancel'): AgentRequestRecord[]
  assertRequestSequence(expected: string[]): void
  assertSafeRequests(): void
}

const summary = {
  id: 7, title: '企业智能导购', status: 'ACTIVE', modelMode: 'MOCK',
  lastActiveAt: occurredAt, createdAt: occurredAt, updatedAt: occurredAt,
}

function success(data: unknown) {
  return JSON.stringify({ code: 200, message: 'success', data })
}

function event(type: string, sequence: number, data: Record<string, unknown> = {}) {
  const payload = { type, sequence, traceId: 'trace-e2e-001', conversationId: 7, messageId: 9, occurredAt, ...data }
  return `id: ${sequence}\nevent: ${type}\ndata: ${JSON.stringify(payload)}\n\n`
}

function pendingAction(scenario: AgentRouteScenario) {
  return {
    pendingActionId: 5, productId: 101, skuId: 202, quantity: 1,
    actionType: 'ADD_TO_CART', status: 'PENDING',
    expiresAt: scenario === 'expired' ? '2020-01-01T00:00:00Z' : expiresAt,
    displayName: 'ThinkBook 14+ 企业开发本',
  }
}

function mainStream(scenario: AgentRouteScenario) {
  const portfolio = scenario === 'portfolio'
  return event('message.started', 0, { status: 'STARTED' })
    + event('message.delta', 1, { delta: portfolio ? '已按预算、内存和开发用途筛选，并核验实时价格与库存。' : '为你筛选了企业级开发本。<script>window.__xss = true</script>' })
    + event('tool.started', 2, { toolName: 'searchProducts', toolCallId: 21, toolStatus: 'STARTED' })
    + event('tool.completed', 3, { toolName: 'searchProducts', toolCallId: 21, toolStatus: 'COMPLETED', durationMs: 128, resultCount: 2 })
    + event('artifact.product-cards', 4, {
      artifactType: 'product-cards', artifactId: 'products-1', products: [
        { productId: 101, skuId: 202, name: portfolio ? 'ThinkBook 14+ 企业开发本' : 'ThinkBook 14+ &lt;img src=x onerror=alert(1)&gt;', subtitle: 'Java / AI 应用开发', imageUrl: null, price: 6999, stock: 12, inStock: true },
        { productId: 102, skuId: 203, name: 'ThinkPad T14', subtitle: null, imageUrl: null, price: 7999, stock: 0, inStock: false },
      ],
    })
    + event('artifact.comparison', 5, {
      artifactType: 'comparison', artifactId: 'comparison-1', comparison: {
        schemaVersion: 'v1',
        products: [
          { productId: 101, name: 'ThinkBook 14+', price: 6999, inStock: true },
          { productId: 102, name: 'ThinkPad T14', price: 7999, inStock: false },
        ],
        dimensions: ['内存'],
        rows: [{ dimension: '内存', values: [{ productId: 101, value: '32GB' }, { productId: 102, value: '16GB' }] }],
        missingProductIds: [], observedAt: occurredAt, summary: 'ThinkBook 性价比更高',
      },
    })
    + event('action.required', 6, { action: pendingAction(scenario) })
    + event('message.completed', 7, {
      status: 'COMPLETED', latencyMs: 640,
      usage: { inputCount: 18, outputCount: 42, totalCount: 60, cachedCount: 0 },
    })
}

function interruptedStream() {
  return event('message.started', 0, { status: 'STARTED' })
    + event('message.delta', 1, { delta: '已保留的前半段' })
    + 'id: 2\nevent: message.delta\ndata: {malformed}\n\n'
}

function replayStream() {
  return event('message.delta', 1, { delta: '重复内容' })
    + event('message.delta', 2, { delta: '，恢复完成' })
    + event('message.completed', 3, { status: 'COMPLETED', latencyMs: 800, usage: null })
}

async function fulfillJson(route: Route, body: string, status = 200) {
  await route.fulfill({ status, contentType: 'application/json; charset=UTF-8', body })
}

function record(request: Request): AgentRequestRecord {
  return {
    method: request.method(), pathname: new URL(request.url()).pathname,
    headers: request.headers(), body: request.postData(),
  }
}

export async function installAgentRoutes(page: Page, scenario: AgentRouteScenario = 'main'): Promise<AgentRouteFixture> {
  const requests: AgentRequestRecord[] = []
  await page.route('**/agent/**', async route => {
    const request = route.request()
    const entry = record(request)
    requests.push(entry)
    const url = new URL(request.url())
    const path = url.pathname

    if (request.method() === 'GET' && path === '/agent/conversations') {
      await fulfillJson(route, success({ items: [], page: 0, size: 20, hasNext: false }))
      return
    }
    if (request.method() === 'POST' && path === '/agent/conversations') {
      await fulfillJson(route, success(summary))
      return
    }
    if (request.method() === 'GET' && path === '/agent/conversations/7') {
      await fulfillJson(route, success({ ...summary, messages: [] }))
      return
    }
    if (request.method() === 'GET' && path === '/agent/actions/pending') {
      expect(url.searchParams.get('conversationId')).toBe('7')
      await fulfillJson(route, success(null))
      return
    }
    if (request.method() === 'GET' && path === '/enterprise/agent/actions/pending') {
      expect(url.searchParams.get('conversationId')).toBe('7')
      await fulfillJson(route, success(null))
      return
    }
    if (request.method() === 'POST' && path === '/agent/conversations/7/messages') {
      await route.fulfill({
        status: 200, headers: { 'Content-Type': 'text/event-stream; charset=UTF-8', 'Cache-Control': 'no-cache' },
        body: scenario === 'disconnect' ? interruptedStream() : mainStream(scenario),
      })
      return
    }
    if (request.method() === 'GET' && path === '/agent/conversations/7/messages/9/events') {
      await route.fulfill({ status: 200, headers: { 'Content-Type': 'text/event-stream' }, body: replayStream() })
      return
    }
    if (request.method() === 'POST' && path === '/agent/actions/5/confirm') {
      if (scenario === 'rate-limited') {
        await fulfillJson(route, JSON.stringify({ code: 'RATE_LIMITED', message: 'raw internal limit details', traceId: 'trace-rate-001' }), 429)
      } else {
        await fulfillJson(route, success({
          actionId: 5,
          cartItemId: scenario === 'replayed' ? null : 88,
          quantity: scenario === 'replayed' ? 0 : 1,
          replayed: scenario === 'replayed',
        }))
      }
      return
    }
    if (request.method() === 'POST' && path === '/agent/actions/5/cancel') {
      await fulfillJson(route, success(null))
      return
    }
    await route.fulfill({ status: 404, body: 'unhandled Agent fixture route' })
  })

  return {
    requests,
    actionCalls(kind) { return requests.filter(item => item.pathname === `/agent/actions/5/${kind}`) },
    assertRequestSequence(expected) {
      const actual = requests.map(request => `${request.method} ${request.pathname}`)
      expect(actual, `Unexpected Agent request sequence:\n${actual.join('\n')}`).toEqual(expected)
    },
    assertSafeRequests() {
      for (const request of requests) {
        expect(request.headers.authorization, `${request.method} ${request.pathname} must not add Authorization`).toBeUndefined()
        expect(`${request.pathname}\n${request.body ?? ''}`).not.toMatch(/memberId|DASHSCOPE|qwen[_-]?key|sk-[a-z0-9]/i)
      }
    },
  }
}
