import { createPinia, setActivePinia } from 'pinia'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { AgentClient } from '../api/agent-client'
import type { AgentSseEvent } from '../api/agent-types'
import AgentWorkbench from './AgentWorkbench.vue'
import { useConversationStore } from '../stores/conversation'

const workbenchCss = readFileSync(resolve(process.cwd(), 'src/styles/workbench.css'), 'utf8')
const tokensCss = readFileSync(resolve(process.cwd(), 'src/styles/tokens.css'), 'utf8')

const now = '2026-08-09T01:02:03Z'
const summary = (id: number, title = `会话 ${id}`) => ({ id, title, status: 'ACTIVE', modelMode: 'AI', lastActiveAt: now, createdAt: now, updatedAt: now })

describe('AgentWorkbench', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    Object.defineProperty(window, 'innerWidth', { configurable: true, writable: true, value: 1440 })
  })

  it('loads, selects and sends through the real store/client without duplicate posts', async () => {
    let finish!: () => void
    const client = {
      listConversations: vi.fn(async () => ({ items: [summary(1)], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async (id: number) => ({ ...summary(id), messages: [{ id: 9, role: 'USER', content: '历史问题', createdAt: now }] })),
      createConversation: vi.fn(async (title: string) => summary(2, title)),
      streamMessage: vi.fn(async () => new Promise<void>(resolve => { finish = resolve })),
    } as unknown as AgentClient
    const store = useConversationStore(client)
    const wrapper = mount(AgentWorkbench, { props: { store }, attachTo: document.body })
    await flushPromises()
    expect(client.listConversations).toHaveBeenCalledOnce()
    await wrapper.get('[data-testid="conversation-1"]').trigger('click')
    await flushPromises()
    expect(client.getConversation).toHaveBeenCalledWith(1)
    expect(wrapper.text()).toContain('历史问题')

    const input = wrapper.get('textarea')
    await input.setValue('推荐办公电脑')
    await input.trigger('keydown', { key: 'Enter' })
    await input.trigger('keydown', { key: 'Enter' })
    await flushPromises()
    expect(client.streamMessage).toHaveBeenCalledOnce()
    expect(wrapper.text()).toContain('推荐办公电脑')
    finish()
    await flushPromises()
    wrapper.unmount()
  })

  it('creates one conversation on double click and derives a useful first-message title', async () => {
    const client = {
      listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })),
      createConversation: vi.fn(async (title: string) => summary(3, title)),
      getConversation: vi.fn(async (id: number) => ({ ...summary(id), messages: [] })),
      streamMessage: vi.fn(async () => undefined),
    } as unknown as AgentClient
    const store = useConversationStore(client)
    const wrapper = mount(AgentWorkbench, { props: { store } })
    await flushPromises()
    const create = wrapper.get('[data-testid="create-conversation"]')
    await Promise.all([create.trigger('click'), create.trigger('click')])
    await flushPromises()
    expect(client.createConversation).toHaveBeenCalledOnce()
    expect(client.getConversation).toHaveBeenCalledWith(3)
  })

  it('preserves a failed message and retries without duplicating it', async () => {
    const streamMessage = vi.fn()
      .mockRejectedValueOnce(Object.assign(new Error('offline'), { code: 'NETWORK_ERROR' }))
      .mockResolvedValueOnce(undefined)
    const client = {
      listConversations: vi.fn(async () => ({ items: [summary(1)], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => ({ ...summary(1), messages: [] })), streamMessage,
    } as unknown as AgentClient
    const store = useConversationStore(client)
    const wrapper = mount(AgentWorkbench, { props: { store } })
    await flushPromises()
    await wrapper.get('[data-testid="conversation-1"]').trigger('click')
    await flushPromises()
    await wrapper.get('textarea').setValue('保留这条消息')
    await wrapper.get('textarea').trigger('keydown', { key: 'Enter' })
    await flushPromises()
    expect(wrapper.findAll('[data-role="USER"]')).toHaveLength(1)
    await wrapper.get('[data-testid="retry-message"]').trigger('click')
    await flushPromises()
    expect(streamMessage).toHaveBeenCalledTimes(2)
    expect(wrapper.findAll('[data-role="USER"]')).toHaveLength(1)
  })

  it('shows actionable guidance without exposing protocol error codes', async () => {
    const client = {
      listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })),
    } as unknown as AgentClient
    const store = useConversationStore(client)
    store.errorCode = 'INVALID_REST_RESPONSE'
    const wrapper = mount(AgentWorkbench, { props: { store } })
    await flushPromises()

    expect(wrapper.text()).toContain('响应数据异常，请重新发送请求。')
    expect(wrapper.text()).not.toContain('INVALID_REST_RESPONSE')
  })

  it('aborts active streaming and implements responsive drawers with focus return', async () => {
    const client = {
      listConversations: vi.fn(async () => ({ items: [summary(1)], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => ({ ...summary(1), messages: [] })),
      streamMessage: vi.fn(async (_id, _content, _event, signal?: AbortSignal) => new Promise<void>((_resolve, reject) => signal?.addEventListener('abort', () => reject(new DOMException('stop', 'AbortError'))))),
    } as unknown as AgentClient
    const store = useConversationStore(client)
    const wrapper = mount(AgentWorkbench, { props: { store }, attachTo: document.body })
    await flushPromises()
    await wrapper.get('[data-testid="conversation-1"]').trigger('click')
    await flushPromises()
    await wrapper.get('textarea').setValue('停止测试')
    await wrapper.get('textarea').trigger('keydown', { key: 'Enter' })
    await flushPromises()
    await wrapper.get('[data-testid="stop-message"]').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('本次生成已停止')

    window.innerWidth = 1100
    window.dispatchEvent(new Event('resize'))
    await wrapper.vm.$nextTick()
    expect(wrapper.classes()).toContain('is-tablet')
    const traceTrigger = wrapper.get('[data-testid="toggle-trace"]')
    await traceTrigger.trigger('click')
    expect(wrapper.get('.insight-rail').classes()).toContain('is-open')
    await wrapper.get('.drawer-close').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.activeElement).toBe(traceTrigger.element)

    window.innerWidth = 800
    window.dispatchEvent(new Event('resize'))
    await wrapper.vm.$nextTick()
    expect(wrapper.classes()).toContain('is-mobile')
    const navTrigger = wrapper.get('[data-testid="toggle-navigation"]')
    await navTrigger.trigger('click')
    expect(wrapper.get('[data-testid="sidebar-shell"]').classes()).toContain('is-open')
    await wrapper.get('[data-testid="close-navigation"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.activeElement).toBe(navTrigger.element)
    wrapper.unmount()
  })

  it('treats the mobile navigation as a modal with initial focus, a focus trap and every close return path', async () => {
    window.innerWidth = 800
    const client = {
      listConversations: vi.fn(async () => ({ items: [summary(1)], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async (id: number) => ({ ...summary(id), messages: [] })),
    } as unknown as AgentClient
    const wrapper = mount(AgentWorkbench, { props: { store: useConversationStore(client) }, attachTo: document.body })
    await flushPromises()
    const trigger = wrapper.get('[data-testid="toggle-navigation"]')

    await trigger.trigger('click')
    await wrapper.vm.$nextTick()
    const drawer = wrapper.get('[data-testid="sidebar-shell"]')
    const close = wrapper.get('[data-testid="close-navigation"]')
    expect(drawer.attributes()).toMatchObject({ role: 'dialog', 'aria-modal': 'true' })
    expect(document.activeElement).toBe(close.element)

    await drawer.trigger('keydown', { key: 'Tab', shiftKey: true })
    const enabled = drawer.findAll('button:not([disabled])')
    expect(document.activeElement).toBe(enabled.at(-1)?.element)
    ;(enabled.at(-1)?.element as HTMLButtonElement).focus()
    await drawer.trigger('keydown', { key: 'Tab' })
    expect(document.activeElement).toBe(close.element)

    await drawer.trigger('keydown', { key: 'Escape' })
    await wrapper.vm.$nextTick()
    expect(drawer.classes()).not.toContain('is-open')
    expect(document.activeElement).toBe(trigger.element)

    await trigger.trigger('click')
    await wrapper.vm.$nextTick()
    await wrapper.get('.drawer-scrim').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.activeElement).toBe(trigger.element)

    await trigger.trigger('click')
    await wrapper.vm.$nextTick()
    await wrapper.get('[data-testid="conversation-1"]').trigger('click')
    await flushPromises()
    expect(client.getConversation).toHaveBeenCalledWith(1)
    expect(document.activeElement).toBe(trigger.element)
    wrapper.unmount()
  })

  it('treats the tablet insight rail as a modal and restores trace-trigger focus on Escape', async () => {
    window.innerWidth = 1100
    const client = { listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })) } as unknown as AgentClient
    const wrapper = mount(AgentWorkbench, { props: { store: useConversationStore(client) }, attachTo: document.body })
    await flushPromises()
    const trigger = wrapper.get('[data-testid="toggle-trace"]')
    await trigger.trigger('click')
    await wrapper.vm.$nextTick()
    const drawer = wrapper.get('.insight-rail')
    const close = wrapper.get('.drawer-close')
    expect(drawer.attributes()).toMatchObject({ role: 'dialog', 'aria-modal': 'true' })
    expect(document.activeElement).toBe(close.element)
    await drawer.trigger('keydown', { key: 'Tab' })
    expect(document.activeElement).toBe(close.element)
    await drawer.trigger('keydown', { key: 'Escape' })
    await wrapper.vm.$nextTick()
    expect(document.activeElement).toBe(trigger.element)
    wrapper.unmount()
  })

  it('keeps desktop landmarks non-modal and codifies horizontal-overflow protections', async () => {
    const client = { listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })) } as unknown as AgentClient
    const wrapper = mount(AgentWorkbench, { props: { store: useConversationStore(client) } })
    await flushPromises()
    expect(wrapper.get('[data-testid="sidebar-shell"]').attributes('role')).toBeUndefined()
    expect(wrapper.get('.insight-rail').attributes('aria-modal')).toBeUndefined()
    expect(workbenchCss).toMatch(/\.agent-workbench\s*\{[^}]*grid-template-columns:\s*236px minmax\(0, 1fr\)/s)
    expect(workbenchCss).toMatch(/\.workbench-main\s*\{[^}]*min-width:\s*0/s)
    expect(workbenchCss).toMatch(/@media \(max-width:\s*899px\)[\s\S]*?\.agent-workbench\s*\{[^}]*grid-template-columns:\s*minmax\(0, 1fr\)/)
    expect(tokensCss).toMatch(/body\s*\{[^}]*min-width:\s*320px/s)
  })

  it('renders live artifacts once and replaces the placeholder with the auditable trace panel', async () => {
    const client = { listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })) } as unknown as AgentClient
    const store = useConversationStore(client)
    store.products = [{ productId: 1, name: '企业级开发本', price: 0, inStock: true }]
    store.comparison = {
      schemaVersion: 'v1', products: [{ productId: 1, name: '企业级开发本', price: 0, inStock: true }],
      dimensions: ['重量'], rows: [{ dimension: '重量', values: [{ productId: 1, value: '1.5kg' }] }],
      missingProductIds: [], observedAt: now, summary: '真实后端对比',
    }
    store.toolRuns = {
      2: { toolCallId: 2, sequence: 2, toolName: 'searchProducts', status: 'COMPLETED', durationMs: 12, resultCount: 1, errorCode: null, occurredAt: now, completedAt: now },
    }
    const wrapper = mount(AgentWorkbench, { props: { store } })
    await flushPromises()

    expect(wrapper.findAll('[data-testid="product-card"]')).toHaveLength(1)
    expect(wrapper.findAll('.product-comparison')).toHaveLength(1)
    expect(wrapper.findAll('[data-testid="tool-run"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('这里展示服务端操作审计，不展示模型思维链')
    expect(wrapper.find('.insight-empty').exists()).toBe(false)
  })

  it('wires manual recovery and explicit cart approval through the injected store client', async () => {
    const replayEvents = vi.fn(async (_conversationId, _messageId, _lastSequence, onEvent: (event: AgentSseEvent) => void) => {
      onEvent({
        type: 'message.completed', sequence: 3, traceId: 'trace-1', conversationId: 7, messageId: 9,
        occurredAt: now, status: 'COMPLETED', latencyMs: 10, usage: null,
      })
    })
    const confirmAction = vi.fn(async () => ({ actionId: 5, cartItemId: 88, quantity: 1, replayed: false }))
    const client = {
      listConversations: vi.fn(async () => ({ items: [], page: 0, size: 20, hasNext: false })),
      replayEvents, confirmAction, cancelAction: vi.fn(async () => undefined),
    } as unknown as AgentClient
    const store = useConversationStore(client)
    Object.assign(store, {
      activeConversationId: 7, activeMessageId: 9, lastSequence: 2, traceId: 'trace-1',
      assistantDraft: '保留的回答', interrupted: true,
      pendingAction: {
        pendingActionId: 5, productId: 101, skuId: 202, quantity: 1, actionType: 'ADD_TO_CART',
        status: 'PENDING', expiresAt: '2099-08-09T01:02:03Z', displayName: '企业开发本',
      },
    })
    const wrapper = mount(AgentWorkbench, { props: { store } })
    await flushPromises()
    await wrapper.get('[data-testid="recover-response"]').trigger('click')
    await flushPromises()
    expect(replayEvents).toHaveBeenCalledWith(7, 9, 2, expect.any(Function), expect.any(AbortSignal))
    expect(wrapper.text()).toContain('保留的回答')

    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    expect(confirmAction).toHaveBeenCalledOnce()
    expect(wrapper.text()).toContain('已加入购物车')
  })

  it('does not expose an action mutation control from historical structured content', async () => {
    const confirmAction = vi.fn()
    const client = {
      listConversations: vi.fn(async () => ({ items: [summary(1)], page: 0, size: 20, hasNext: false })),
      getConversation: vi.fn(async () => ({ ...summary(1), messages: [{
        id: 9, role: 'ASSISTANT', content: '已处理的历史推荐', createdAt: now,
        structuredContent: {
          schemaVersion: 'v1', artifacts: [], actions: [{
            pendingActionId: 5, productId: 101, skuId: 202, quantity: 1, actionType: 'ADD_TO_CART',
            status: 'PENDING', expiresAt: '2020-01-01T00:00:00Z', displayName: '历史动作',
          }],
        },
      }] })),
      confirmAction,
    } as unknown as AgentClient
    const wrapper = mount(AgentWorkbench, { props: { store: useConversationStore(client) } })
    await flushPromises()
    await wrapper.get('[data-testid="conversation-1"]').trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('已处理的历史推荐')
    expect(wrapper.find('[data-testid="confirm-cart"]').exists()).toBe(false)
    expect(confirmAction).not.toHaveBeenCalled()
  })
})
