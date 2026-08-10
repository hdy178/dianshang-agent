import { describe, expect, it } from 'vitest'
import { resolveAssetUrl } from './asset-url'

describe('resolveAssetUrl', () => {
  it('keeps external images and resolves portal catalog assets', () => {
    expect(resolveAssetUrl('https://cdn.example.test/a.jpg')).toBe('https://cdn.example.test/a.jpg')
    expect(resolveAssetUrl('/local/products/1001.jpg')).toContain('/local/products/1001.jpg')
    expect(resolveAssetUrl(null)).toBeNull()
  })
})
