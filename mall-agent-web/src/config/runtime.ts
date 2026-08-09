export type AgentRuntime = 'local' | 'prod' | 'unknown'

export interface AgentRuntimeDisplay {
  runtime: AgentRuntime
  label: string
  warning: boolean
}

export function resolveAgentRuntime(value: string | undefined): AgentRuntimeDisplay {
  if (value === 'local') return { runtime: 'local', label: 'LOCAL MOCK', warning: false }
  if (value === 'prod') return { runtime: 'prod', label: 'PROD · qwen-plus', warning: false }
  return { runtime: 'unknown', label: 'UNKNOWN', warning: true }
}
