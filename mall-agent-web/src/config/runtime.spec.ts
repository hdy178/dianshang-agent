import { describe, expect, it } from 'vitest'
import { resolveAgentRuntime } from './runtime'

describe('resolveAgentRuntime', () => {
  it.each([
    ['local', 'LOCAL MOCK', false],
    ['prod', 'PROD · AI MODEL', false],
    ['unexpected', 'UNKNOWN', true],
    [undefined, 'UNKNOWN', true],
  ])('maps %s to a build-time badge', (value, label, warning) => {
    expect(resolveAgentRuntime(value)).toEqual(expect.objectContaining({ label, warning }))
  })

  it('uses the configured production model label without assuming a provider', () => {
    expect(resolveAgentRuntime('prod', 'GLM-5.2')).toEqual({
      runtime: 'prod',
      label: 'PROD · GLM-5.2',
      warning: false,
    })
  })
})
