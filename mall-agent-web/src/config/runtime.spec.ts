import { describe, expect, it } from 'vitest'
import { resolveAgentRuntime } from './runtime'

describe('resolveAgentRuntime', () => {
  it.each([
    ['local', 'LOCAL MOCK', false],
    ['prod', 'PROD · qwen-plus', false],
    ['unexpected', 'UNKNOWN', true],
    [undefined, 'UNKNOWN', true],
  ])('maps %s to a build-time badge', (value, label, warning) => {
    expect(resolveAgentRuntime(value)).toEqual(expect.objectContaining({ label, warning }))
  })
})
