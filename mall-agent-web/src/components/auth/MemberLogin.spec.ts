import { mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'
import MemberLogin from './MemberLogin.vue'

describe('MemberLogin', () => {
  it('authenticates once with trimmed username and keeps the password inside the submit call', async () => {
    const authenticate = vi.fn(async () => undefined)
    const wrapper = mount(MemberLogin, { props: { authenticate } })

    await wrapper.get('input[name="username"]').setValue(' member ')
    await wrapper.get('input[name="password"]').setValue('secret')
    await wrapper.get('form').trigger('submit')

    expect(authenticate).toHaveBeenCalledWith('member', 'secret')
    expect(wrapper.emitted('authenticated')).toHaveLength(1)
    expect(wrapper.get('input[name="password"]').element).toHaveProperty('value', '')
  })

  it('shows a stable error and never renders raw authentication failures', async () => {
    const authenticate = vi.fn(async () => { throw new Error('Bearer private-token') })
    const wrapper = mount(MemberLogin, { props: { authenticate } })
    await wrapper.get('input[name="username"]').setValue('member')
    await wrapper.get('input[name="password"]').setValue('wrong')

    await wrapper.get('form').trigger('submit')

    expect(wrapper.get('[role="alert"]').text()).toBe('登录失败，请检查账号或密码。')
    expect(wrapper.text()).not.toContain('private-token')
  })
})
