const portalBaseUrl = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/u, '') ?? ''

/** Resolve catalog assets against the portal that owns the product data. */
export function resolveAssetUrl(value: string | null | undefined): string | null {
  if (!value) return null
  if (value.startsWith('/local/') || value.startsWith('/static/')) return `${portalBaseUrl}${value}`
  return value
}
