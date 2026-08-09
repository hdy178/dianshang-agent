import { beforeEach, describe, expect, it } from 'vitest'
import {
  AGENT_CHECKPOINT_KEY,
  clearAgentCheckpoint,
  readAgentCheckpoint,
  writeAgentCheckpoint,
} from './useAgentReconnect'

describe('minimal Agent reconnect checkpoint', () => {
  beforeEach(() => sessionStorage.clear())

  it('writes an exact versioned allowlisted session record and no output or identity fields', () => {
    writeAgentCheckpoint({ conversationId: 7, messageId: 9, lastSequence: 4 })
    const raw = sessionStorage.getItem(AGENT_CHECKPOINT_KEY)
    expect(raw).toBe('{"version":1,"conversationId":7,"messageId":9,"lastSequence":4}')
    expect(raw).not.toMatch(/content|draft|message(?:s)?"|action|tool|token|jwt|cookie|member|trace|model|key/i)
    expect(localStorage.length).toBe(0)
  })

  it.each([
    '{bad',
    '{"version":2,"conversationId":7,"messageId":9,"lastSequence":4}',
    '{"version":1,"conversationId":7,"messageId":9,"lastSequence":4,"traceId":"no"}',
    '{"version":1,"conversationId":0,"messageId":9,"lastSequence":4}',
    '{"version":1,"conversationId":7,"messageId":9,"lastSequence":-1}',
    `{"version":1,"conversationId":7,"messageId":9,"lastSequence":4,"padding":"${'x'.repeat(300)}"}`,
  ])('removes malformed, unknown, extra-field or oversized data without throwing', raw => {
    sessionStorage.setItem(AGENT_CHECKPOINT_KEY, raw)
    expect(readAgentCheckpoint()).toBeNull()
    expect(sessionStorage.getItem(AGENT_CHECKPOINT_KEY)).toBeNull()
  })

  it('degrades safely when storage access throws and clears only the Agent key', () => {
    const storage = {
      getItem: () => { throw new DOMException('blocked') },
      setItem: () => { throw new DOMException('blocked') },
      removeItem: () => { throw new DOMException('blocked') },
    } as unknown as Storage
    expect(() => writeAgentCheckpoint({ conversationId: 7, messageId: 9, lastSequence: 0 }, storage)).not.toThrow()
    expect(readAgentCheckpoint(storage)).toBeNull()
    expect(() => clearAgentCheckpoint(storage)).not.toThrow()

    sessionStorage.setItem('unrelated', 'keep')
    sessionStorage.setItem(AGENT_CHECKPOINT_KEY, '{}')
    clearAgentCheckpoint()
    expect(sessionStorage.getItem('unrelated')).toBe('keep')
  })
})
