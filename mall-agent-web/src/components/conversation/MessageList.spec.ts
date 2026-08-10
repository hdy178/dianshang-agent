import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import MessageList from './MessageList.vue'

describe('MessageList', () => {
  it('renders model content as plain text and announces a streaming response', () => {
    const payload = '<img src=x onerror=alert(1)>'
    const wrapper = mount(MessageList, {
      props: { messages: [{ id: 1, role: 'ASSISTANT', content: payload }], assistantDraft: '正在生成', busy: true },
    })
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.text()).toContain(payload)
    expect(wrapper.get('[aria-live="polite"]').text()).toContain('正在生成')
  })

  it('renders markdown product rows as compact cards instead of a raw table', () => {
    const wrapper = mount(MessageList, {
      props: {
        messages: [{
          id: 1,
          role: 'ASSISTANT',
          content: '推荐以下商品：\n| 商品名称 | 价格 | 库存 |\n| --- | --- | --- |\n| Logitech K400 无线键盘 | ¥158.04 | ✅ 有货 |',
        }],
        assistantDraft: '', busy: false,
      },
    })

    expect(wrapper.get('[data-testid="inline-product-list"]').text()).toContain('Logitech K400 无线键盘')
    expect(wrapper.text()).not.toContain('| --- | --- | --- |')
  })

  it.each([
    [{ interrupted: true }, '本次生成已停止'],
    [{ errorCode: 'NETWORK_ERROR' }, '消息发送失败'],
  ])('renders resilient terminal feedback', (extra, message) => {
    const wrapper = mount(MessageList, { props: { messages: [], assistantDraft: '', busy: false, ...extra } })
    expect(wrapper.text()).toContain(message)
  })

  it.each([
    ['RECOVERY_RESTART_REQUIRED', '无法恢复本次响应，请重新发送请求'],
    ['RECOVERY_RATE_LIMITED', '恢复请求过于频繁，请稍后重试'],
    ['SSE_SEQUENCE_GAP', '响应数据异常，请重新发送请求'],
    ['MALFORMED_EVENT_JSON', '响应数据异常，请重新发送请求'],
    ['Bearer secret-response-message', '消息发送失败，请稍后重试'],
  ])('maps %s to safe guidance without rendering the raw code', (errorCode, guidance) => {
    const wrapper = mount(MessageList, {
      props: { messages: [], assistantDraft: '已保留', busy: false, errorCode },
    })
    const alert = wrapper.get('[role="alert"]')
    expect(alert.text()).toContain(guidance)
    expect(wrapper.text()).not.toContain(errorCode)
    expect(wrapper.html()).not.toContain('secret-response-message')
  })

  it('distinguishes a live rate limit from a recovery rate limit without exposing either code', () => {
    const live = mount(MessageList, {
      props: { messages: [], assistantDraft: '', busy: false, errorCode: 'RATE_LIMITED' },
    })
    const recovery = mount(MessageList, {
      props: { messages: [], assistantDraft: '已保留', busy: false, errorCode: 'RECOVERY_RATE_LIMITED' },
    })

    expect(live.get('[role="alert"]').text()).toBe('请求过于频繁，请稍后重试。')
    expect(live.text()).not.toContain('恢复')
    expect(live.text()).not.toContain('RATE_LIMITED')
    expect(recovery.get('[role="alert"]').text()).toBe('恢复请求过于频繁，请稍后重试。')
    expect(recovery.text()).not.toContain('RECOVERY_RATE_LIMITED')
  })

  it('does not steal scroll when reading history and offers return-to-latest', async () => {
    const wrapper = mount(MessageList, { props: { messages: [], assistantDraft: '', busy: false } })
    const viewport = wrapper.get('[data-testid="message-scroll"]')
    Object.defineProperties(viewport.element, {
      scrollHeight: { configurable: true, value: 1000 },
      clientHeight: { configurable: true, value: 300 },
      scrollTop: { configurable: true, writable: true, value: 100 },
    })
    await viewport.trigger('scroll')
    await wrapper.setProps({ assistantDraft: '新消息', busy: true })
    expect(wrapper.find('[data-testid="return-latest"]').exists()).toBe(true)
    await wrapper.get('[data-testid="return-latest"]').trigger('click')
    expect((viewport.element as HTMLElement).scrollTop).toBe(1000)
  })
})
