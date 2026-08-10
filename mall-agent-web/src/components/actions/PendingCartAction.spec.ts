import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'
import { AgentApiError } from '../../api/agent-client'
import type { PendingCartAction as PendingAction } from '../../api/agent-types'
import PendingCartAction from './PendingCartAction.vue'

const action = (overrides: Partial<PendingAction> = {}): PendingAction => ({
  pendingActionId: 5,
  productId: 101,
  skuId: 202,
  quantity: 1,
  actionType: 'ADD_TO_CART',
  status: 'PENDING',
  expiresAt: '2099-08-09T01:02:03Z',
  displayName: 'ThinkBook 14+',
  ...overrides,
})

describe('PendingCartAction', () => {
  it('never calls the mutation on render and prevents a double confirm while in flight', async () => {
    let resolve!: (value: { actionId: number, cartItemId: number | null, quantity: number, replayed: boolean }) => void
    const confirm = vi.fn(() => new Promise<{ actionId: number, cartItemId: number | null, quantity: number, replayed: boolean }>(done => { resolve = done }))
    const cancel = vi.fn()
    const wrapper = mount(PendingCartAction, { attachTo: document.body, props: { action: action(), confirm, cancel } })
    expect(confirm).not.toHaveBeenCalled()
    expect(cancel).not.toHaveBeenCalled()

    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    expect(confirm).toHaveBeenCalledOnce()
    expect(cancel).not.toHaveBeenCalled()
    expect(wrapper.get('[data-testid="confirm-cart"]').attributes('disabled')).toBeDefined()
    expect(wrapper.get('[data-testid="cancel-cart"]').attributes('disabled')).toBeDefined()

    resolve({ actionId: 5, cartItemId: 88, quantity: 1, replayed: false })
    await flushPromises()
    expect(wrapper.get('[data-testid="action-result"]').text()).toContain('已加入购物车')
    expect(wrapper.text()).toContain('购物车条目：88')
    expect(wrapper.get('[data-testid="pending-cart-action"]').classes()).toContain('is-success')
    expect(wrapper.get('[data-testid="action-state"]').text()).toBe('已完成')
    expect(wrapper.text()).not.toContain('需要你的明确确认')
    expect(wrapper.text()).not.toContain('PENDING')
    expect(document.activeElement).toBe(wrapper.get('[data-testid="action-result"]').element)
    wrapper.unmount()
  })

  it.each([
    [{ actionId: 5, cartItemId: 88, quantity: 0, replayed: true }, '该操作已完成'],
    [{ actionId: 5, cartItemId: 88, quantity: 1, replayed: true }, '该操作已完成'],
    [{ actionId: 5, cartItemId: null, quantity: 1, replayed: false }, '已加入购物车'],
  ])('maps confirmation receipts without inventing cart state (%o)', async (receipt, expected) => {
    const wrapper = mount(PendingCartAction, { props: { action: action(), confirm: vi.fn(async () => receipt), cancel: vi.fn() } })
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain(expected)
    if (receipt.cartItemId === null) expect(wrapper.text()).not.toContain('购物车条目')
  })

  it('cancels only after an explicit click and locks the resolved action', async () => {
    const cancel = vi.fn(async () => undefined)
    const wrapper = mount(PendingCartAction, { props: { action: action(), confirm: vi.fn(), cancel } })
    await wrapper.get('[data-testid="cancel-cart"]').trigger('click')
    await flushPromises()
    expect(cancel).toHaveBeenCalledOnce()
    expect(wrapper.text()).toContain('操作已取消')
    expect(wrapper.get('[data-testid="pending-cart-action"]').classes()).toContain('is-cancelled')
    expect(wrapper.get('[data-testid="action-state"]').text()).toBe('已取消')
    expect(wrapper.find('[data-testid="confirm-cart"]').exists()).toBe(false)
  })

  it('asks the storefront shell to open the cart after a successful embedded action', async () => {
    window.history.replaceState({}, '', '/?embedded=1')
    const parent = { postMessage: vi.fn() }
    const originalParent = window.parent
    Object.defineProperty(window, 'parent', { configurable: true, value: parent })
    const wrapper = mount(PendingCartAction, { props: {
      action: action(),
      confirm: vi.fn(async () => ({ actionId: 5, cartItemId: 88, quantity: 1, replayed: false })),
      cancel: vi.fn(),
    } })
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    await wrapper.get('[data-testid="action-result"] button').trigger('click')
    expect(parent.postMessage).toHaveBeenCalledWith(
      { type: 'mall:agent:navigate', path: 'cart' },
      window.location.origin,
    )
    Object.defineProperty(window, 'parent', { configurable: true, value: originalParent })
    window.history.replaceState({}, '', '/')
  })

  it('renders and confirms an enterprise order action without inventing cart fields', async () => {
    const confirm = vi.fn(async () => ({
      actionId: 6, actionType: 'CREATE_ORDER' as const, status: 'EXECUTED',
      resultType: 'CHECKOUT', resultId: 901, replayed: false,
    }))
    const wrapper = mount(PendingCartAction, { props: {
      action: action({
        pendingActionId: 6, actionType: 'CREATE_ORDER', displayName: '创建订单',
        productId: undefined, skuId: undefined, quantity: undefined,
      }),
      confirm,
      cancel: vi.fn(),
    } })

    expect(wrapper.text()).toContain('创建订单')
    expect(wrapper.text()).toContain('确认下单')
    expect(wrapper.text()).not.toContain('SKU')
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenCalledWith(6, 'CREATE_ORDER')
    expect(wrapper.text()).toContain('订单已创建')
    expect(wrapper.text()).toContain('业务编号：901')
    expect(wrapper.text()).toContain('查看我的订单')
  })

  it('renders a shop-scoped human-service handoff confirmation', async () => {
    const wrapper = mount(PendingCartAction, { props: {
      action: action({
        pendingActionId: 7, actionType: 'HUMAN_HANDOFF', displayName: '转接店铺人工客服',
        productId: undefined, skuId: undefined, quantity: undefined,
      }),
      confirm: vi.fn(async () => ({
        actionId: 7, actionType: 'HUMAN_HANDOFF' as const, status: 'EXECUTED',
        resultType: 'CUSTOMER_SERVICE_CONVERSATION', resultId: 902, replayed: false,
      })),
      cancel: vi.fn(),
    } })

    expect(wrapper.text()).toContain('确认转接')
    expect(wrapper.text()).toContain('所属店铺的人工客服队列')
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('已转接店铺人工客服')
    expect(wrapper.text()).not.toContain('去购物车结算')
  })

  it.each([
    [new AgentApiError('ACTION_EXPIRED', 409, 'trace-expired'), '确认已过期，请重新发起请求'],
    [new AgentApiError('ACTION_CONFLICT', 409, 'trace-conflict'), '操作状态已变化，请刷新会话后重试'],
    [new AgentApiError('RESOURCE_HIDDEN', 404, 'trace-hidden'), '无法访问该操作，请重新发起请求'],
    [new AgentApiError('RATE_LIMITED', 429, 'trace-rate'), '操作过于频繁，请稍后重试'],
    [new AgentApiError('NETWORK_ERROR'), '网络连接异常，请检查网络后重试'],
  ])('shows safe retryable guidance and trace metadata for %s', async (failure, expected) => {
    const confirm = vi.fn(async () => { throw failure })
    const wrapper = mount(PendingCartAction, { props: { action: action(), confirm, cancel: vi.fn() } })
    await wrapper.get('[data-testid="confirm-cart"]').trigger('click')
    await flushPromises()
    const alert = wrapper.get('[data-testid="action-result"]')
    expect(alert.text()).toContain(expected)
    if (failure.traceId) expect(alert.text()).toContain(failure.traceId)
    expect(alert.text()).not.toContain(failure.message)
    expect(wrapper.get('[data-testid="confirm-cart"]').attributes('disabled')).toBeUndefined()
    expect(wrapper.get('[data-testid="pending-cart-action"]').classes()).toContain('is-pending')
    expect(wrapper.get('[data-testid="action-state"]').text()).toBe('待确认')
  })

  it('shows only the real DTO fields, a price-authority notice, and disables an expired action', () => {
    const wrapper = mount(PendingCartAction, { props: {
      action: action({ displayName: null, expiresAt: '2020-01-01T00:00:00Z' }), confirm: vi.fn(), cancel: vi.fn(),
    } })
    expect(wrapper.text()).toContain('商品 101')
    expect(wrapper.findAll('dd').map(node => node.text())).toEqual(expect.arrayContaining(['202', '1']))
    expect(wrapper.text()).toContain('最终价格由商城权威服务计算')
    expect(wrapper.text()).not.toMatch(/价格快照|￥|¥/)
    expect(wrapper.text()).toContain('确认已过期')
    expect(wrapper.get('[data-testid="pending-cart-action"]').classes()).toContain('is-expired')
    expect(wrapper.get('[data-testid="action-state"]').text()).toBe('已过期')
    expect(wrapper.find('[data-testid="confirm-cart"]').exists()).toBe(false)
    const expiry = wrapper.get('time')
    expect(expiry.attributes('datetime')).toBe('2020-01-01T00:00:00Z')
    expect(expiry.text()).toBe('2020/01/01 08:00:00')
    expect(wrapper.text()).not.toContain('PENDING')
  })
})
