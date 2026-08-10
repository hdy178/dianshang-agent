import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import MessageComposer from './MessageComposer.vue'

describe('MessageComposer', () => {
  it('is labelled and sends with Enter while Shift+Enter keeps a newline', async () => {
    const wrapper = mount(MessageComposer, { props: { busy: false } })
    const input = wrapper.get('textarea')
    expect(input.attributes('aria-label')).toBe('向智能导购发送消息')
    await input.setValue('推荐一台开发本')
    await input.trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('send')).toEqual([['推荐一台开发本']])

    await input.setValue('第一行')
    await input.trigger('keydown', { key: 'Enter', shiftKey: true })
    expect(wrapper.emitted('send')).toHaveLength(1)
    expect((input.element as HTMLTextAreaElement).value).toBe('第一行')
  })

  it('does not submit blank, over-limit, composing or busy input', async () => {
    const wrapper = mount(MessageComposer, { props: { busy: false, maxLength: 12 } })
    const input = wrapper.get('textarea')
    await input.setValue('   ')
    await input.trigger('keydown', { key: 'Enter' })
    await input.setValue('输入法组合中')
    await input.trigger('compositionstart')
    await input.trigger('keydown', { key: 'Enter', isComposing: true })
    await input.trigger('compositionend')
    await input.setValue('超'.repeat(13))
    await input.trigger('keydown', { key: 'Enter' })
    await wrapper.setProps({ busy: true })
    await input.setValue('不能重复发送')
    await input.trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('send')).toBeUndefined()
    expect(wrapper.text()).toContain('最多 12 个字符')
  })

  it('shows a separate stop control while busy', async () => {
    const wrapper = mount(MessageComposer, { props: { busy: true } })
    expect(wrapper.get('[data-testid="send-message"]').attributes('disabled')).toBeDefined()
    await wrapper.get('[data-testid="stop-message"]').trigger('click')
    expect(wrapper.emitted('stop')).toHaveLength(1)
  })

  it('offers direct entry points for the full shopping flow', async () => {
    const wrapper = mount(MessageComposer, { props: { busy: false } })
    const actions = wrapper.findAll('.quick-action')
    expect(actions.map(action => action.text())).toEqual(['推荐商品', '对比商品', '购物车', '帮我下单', '查订单', '人工客服'])
    await actions[3]!.trigger('click')
    expect(wrapper.emitted('send')).toEqual([['帮我从购物车下单']])
  })
})
