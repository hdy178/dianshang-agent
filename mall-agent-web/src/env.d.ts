/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_AGENT_RUNTIME?: string
  readonly VITE_AGENT_DEV_PROXY?: string
  readonly VITE_AGENT_AUTH_BYPASS?: string
  readonly VITE_AGENT_MODEL_LABEL?: string
}
