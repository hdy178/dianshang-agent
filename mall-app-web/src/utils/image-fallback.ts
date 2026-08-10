export const PRODUCT_IMAGE_FALLBACK = '/static/errorImage.jpg'
export const BRAND_IMAGE_FALLBACK = '/static/icon_home_brand.png'
export const BANNER_IMAGE_FALLBACKS = [
  '/static/temp/banner1.jpg',
  '/static/temp/banner2.jpg',
  '/static/temp/banner3.jpg',
]

export function pickBannerFallback(index: number): string {
  return BANNER_IMAGE_FALLBACKS[index % BANNER_IMAGE_FALLBACKS.length] || PRODUCT_IMAGE_FALLBACK
}
