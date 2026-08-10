export const isLocalCatalogEnabled = (): boolean => {
  if (import.meta.env.VITE_LOCAL_CATALOG === 'true') return true
  if (typeof location === 'undefined') return false
  return location.hostname === 'localhost' || location.hostname === '127.0.0.1'
}

// Keep local fallback images identical to the enterprise catalog seed data.
export const LOCAL_CATALOG_IMAGES: Record<number, string> = {
  910000: '/local/catalog/amazon-2023/B077BNJHVJ.jpg',
  910001: '/local/catalog/amazon-2023/B09432ZFQ6.jpg',
  910002: '/local/catalog/amazon-2023/B0B97BKQJV.jpg',
  910003: '/local/catalog/amazon-2023/B0BRQDRVHB.jpg',
  910004: '/local/catalog/amazon-2023/B09QSNNBBV.jpg',
  910005: '/local/catalog/amazon-2023/B0BKKC4JNY.jpg',
  910006: '/local/catalog/amazon-2023/B001SER460.jpg',
  910007: '/local/catalog/amazon-2023/B0BKFX6FWW.jpg',
  910008: '/local/catalog/amazon-2023/B00SK0FOHG.jpg',
  910009: '/local/catalog/amazon-2023/B08K2T4JFQ.jpg',
  910010: '/local/catalog/amazon-2023/B07T9GCD14.jpg',
  910011: '/local/catalog/amazon-2023/B08B1WQY3D.jpg',
}

export const localCatalogImage = (productId: number): string =>
  LOCAL_CATALOG_IMAGES[productId] || '/static/errorImage.jpg'
