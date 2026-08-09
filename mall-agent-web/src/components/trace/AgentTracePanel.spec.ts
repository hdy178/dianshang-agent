import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { ToolRun } from '../../stores/conversation'
import AgentTracePanel from './AgentTracePanel.vue'

const runs: ToolRun[] = [
  { toolCallId: 22, sequence: 2, toolName: 'compareProducts', status: 'FAILED', durationMs: 81, resultCount: null, errorCode: 'TOOL_TIMEOUT', occurredAt: '2026-08-09T01:02:05+08:00', completedAt: '2026-08-09T01:02:06+08:00' },
  { toolCallId: 10, sequence: 3, toolName: 'searchProducts', status: 'COMPLETED', durationMs: 312, resultCount: 2, errorCode: null, occurredAt: '2026-08-08T18:02:03Z', completedAt: '2026-08-08T18:02:04Z' },
  { toolCallId: 9, sequence: 1, toolName: 'getProductDetails', status: 'STARTED', durationMs: null, resultCount: null, errorCode: null, occurredAt: '2026-08-09T01:02:03Z', completedAt: null },
]

describe('AgentTracePanel', () => {
  it('renders actual server telemetry in deterministic order without reasoning or raw data', () => {
    const wrapper = mount(AgentTracePanel, { props: { runs, usage: { inputCount: 20, outputCount: 5, totalCount: 25, cachedCount: null } } })
    expect(wrapper.findAll('[data-testid="tool-run"]').map(item => item.attributes('data-tool-call-id'))).toEqual(['9', '22', '10'])
    expect(wrapper.text()).toContain('searchProducts')
    expect(wrapper.text()).toContain('312 ms')
    expect(wrapper.text()).toContain('结果 2 条')
    expect(wrapper.text()).toContain('TOOL_TIMEOUT')
    expect(wrapper.text()).toContain('2026-08-09 09:02:04')
    expect(wrapper.text()).toContain('缓存 Token 暂无数据')
    expect(wrapper.text()).toContain('这里展示服务端操作审计，不展示模型思维链')

    const rendered = wrapper.html().toLowerCase()
    for (const forbidden of ['cachehit', 'rawarguments', 'memberid', 'apikey', 'chainofthought', 'recommendation']) {
      expect(rendered).not.toContain(forbidden)
    }
  })

  it('renders nullable usage honestly and emits close from the accessible drawer control', async () => {
    const wrapper = mount(AgentTracePanel, { props: { runs: [], usage: null, closable: true } })
    expect(wrapper.text()).toContain('等待 Agent 执行')
    expect(wrapper.text()).toContain('Token 用量暂无数据')
    const close = wrapper.get('[data-testid="close-trace"]')
    expect(close.attributes('aria-label')).toBe('关闭执行详情')
    await close.trigger('click')
    expect(wrapper.emitted('close')).toHaveLength(1)
  })
})
