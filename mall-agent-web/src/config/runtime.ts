export type AgentRuntime = 'local' | 'prod' | 'unknown'

export interface AgentRuntimeDisplay {
  runtime: AgentRuntime
  label: string
  warning: boolean
}

export function resolveAgentRuntime(value: string | undefined, modelLabel?: string): AgentRuntimeDisplay {
  if (value === 'local') return { runtime: 'local', label: 'LOCAL MOCK', warning: false }
  if (value === 'prod') {
    const configuredLabel = modelLabel?.trim() || 'AI MODEL'
    return { runtime: 'prod', label: `PROD · ${configuredLabel}`, warning: false }
  }
  return { runtime: 'unknown', label: 'UNKNOWN', warning: true }
}
