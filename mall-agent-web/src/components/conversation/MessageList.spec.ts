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

  it.each([
    [{ interrupted: true }, '本次生成已停止'],
    [{ errorCode: 'NETWORK_ERROR' }, '消息发送失败'],
  ])('renders resilient terminal feedback', (extra, message) => {
    const wrapper = mount(MessageList, { props: { messages: [], assistantDraft: '', busy: false, ...extra } })
    expect(wrapper.text()).toContain(message)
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
