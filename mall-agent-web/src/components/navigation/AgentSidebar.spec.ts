import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import AgentSidebar from './AgentSidebar.vue'

const conversation = { id: 7, title: '开发本选购', status: 'ACTIVE', modelMode: 'AI', lastActiveAt: '2026-08-09T01:02:03Z', createdAt: '2026-08-09T01:02:03Z', updatedAt: '2026-08-09T01:02:03Z' }

describe('AgentSidebar', () => {
  it.each([
    ['loading', '正在加载最近会话'],
    ['error', '最近会话加载失败'],
    ['empty', '暂无会话'],
  ] as const)('renders %s state', (status, label) => {
    const wrapper = mount(AgentSidebar, { props: { status, conversations: [], activeConversationId: null } })
    expect(wrapper.text()).toContain(label)
  })

  it('marks the selected conversation and exposes keyboard-native controls', async () => {
    const wrapper = mount(AgentSidebar, { props: { status: 'ready', conversations: [conversation], activeConversationId: 7 } })
    const item = wrapper.get('[data-testid="conversation-7"]')
    expect(item.element.tagName).toBe('BUTTON')
    expect(item.attributes('aria-current')).toBe('page')
    await item.trigger('click')
    expect(wrapper.emitted('select')).toEqual([[7]])
    expect(wrapper.get('[data-testid="preferences-placeholder"]').attributes('disabled')).toBeDefined()
  })
})
