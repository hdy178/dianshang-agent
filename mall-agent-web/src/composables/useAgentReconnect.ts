import { z } from 'zod'

export const AGENT_CHECKPOINT_KEY = 'mall.agent.reconnect'
const MAX_CHECKPOINT_BYTES = 256

const checkpointSchema = z.object({
  version: z.literal(1),
  conversationId: z.number().int().safe().positive(),
  messageId: z.number().int().safe().positive(),
  lastSequence: z.number().int().safe().nonnegative(),
}).strict()

export interface AgentCheckpoint {
  conversationId: number
  messageId: number
  lastSequence: number
}

function browserSessionStorage(): Storage | null {
  try { return typeof window === 'undefined' ? null : window.sessionStorage }
  catch { return null }
}

export function clearAgentCheckpoint(storage: Storage | null = browserSessionStorage()): void {
  try { storage?.removeItem(AGENT_CHECKPOINT_KEY) }
  catch { /* Storage is optional; a blocked browser store must not break a live turn. */ }
}

export function writeAgentCheckpoint(
  checkpoint: AgentCheckpoint,
  storage: Storage | null = browserSessionStorage(),
): void {
  const parsed = checkpointSchema.safeParse({ version: 1, ...checkpoint })
  if (!parsed.success) return
  try { storage?.setItem(AGENT_CHECKPOINT_KEY, JSON.stringify(parsed.data)) }
  catch { /* Degrade to in-memory state when storage is unavailable. */ }
}

export function readAgentCheckpoint(storage: Storage | null = browserSessionStorage()): AgentCheckpoint | null {
  let raw: string | null
  try { raw = storage?.getItem(AGENT_CHECKPOINT_KEY) ?? null }
  catch { return null }
  if (raw === null) return null
  if (new TextEncoder().encode(raw).byteLength > MAX_CHECKPOINT_BYTES) {
    clearAgentCheckpoint(storage)
    return null
  }
  let value: unknown
  try { value = JSON.parse(raw) }
  catch {
    clearAgentCheckpoint(storage)
    return null
  }
  const parsed = checkpointSchema.safeParse(value)
  if (!parsed.success) {
    clearAgentCheckpoint(storage)
    return null
  }
  return {
    conversationId: parsed.data.conversationId,
    messageId: parsed.data.messageId,
    lastSequence: parsed.data.lastSequence,
  }
}
