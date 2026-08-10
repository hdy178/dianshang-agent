import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it } from 'vitest'
import App from './App.vue'

describe('App authentication boundary', () => {
  beforeEach(() => localStorage.clear())

  it('requires an in-memory member login in production before mounting the workbench', async () => {
    const wrapper = mount(App, {
      props: { runtimeValue: 'prod' },
      global: { stubs: { AgentWorkbench: { template: '<div data-test="workbench" />' } } },
    })

    expect(wrapper.findComponent({ name: 'MemberLogin' }).exists()).toBe(true)
    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(false)
    wrapper.findComponent({ name: 'MemberLogin' }).vm.$emit('authenticated')
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(true)
  })

  it('keeps deterministic local mode keyless', () => {
    const wrapper = mount(App, {
      props: { runtimeValue: 'local' },
      global: { stubs: { AgentWorkbench: { template: '<div data-test="workbench" />' } } },
    })
    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(true)
    expect(wrapper.findComponent({ name: 'MemberLogin' }).exists()).toBe(false)
  })

  it('allows an explicit local-host auth bypass while retaining the production runtime', () => {
    const wrapper = mount(App, {
      props: { runtimeValue: 'prod', authBypass: true },
      global: { stubs: { AgentWorkbench: { template: '<div data-test="workbench" />' } } },
    })
    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(true)
    expect(wrapper.findComponent({ name: 'MemberLogin' }).exists()).toBe(false)
  })

  it('reuses a same-origin storefront bearer session without a second login form', () => {
    localStorage.setItem('token', 'Bearer storefront-session-token')
    const wrapper = mount(App, {
      props: { runtimeValue: 'prod' },
      global: { stubs: { AgentWorkbench: { template: '<div data-test="workbench" />' } } },
    })

    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(true)
    expect(wrapper.findComponent({ name: 'MemberLogin' }).exists()).toBe(false)
  })

  it('returns to member login when the reused storefront session has expired', async () => {
    localStorage.setItem('token', 'Bearer expired-storefront-session')
    const wrapper = mount(App, {
      props: { runtimeValue: 'prod' },
      global: { stubs: { AgentWorkbench: { template: '<div data-test="workbench" />' } } },
    })

    window.dispatchEvent(new CustomEvent('mall:agent:authentication-required'))
    await wrapper.vm.$nextTick()

    expect(wrapper.findComponent({ name: 'MemberLogin' }).exists()).toBe(true)
    expect(wrapper.find('[data-test="workbench"]').exists()).toBe(false)
  })
})
