import type { CartItem } from '@/types/cart'

export const CART_COUNT_EVENT = 'mall:cart-count-changed'

export const getCartQuantity = (items: Pick<CartItem, 'quantity'>[] | null | undefined): number =>
  (items || []).reduce((total, item) => total + Math.max(0, Number(item.quantity) || 0), 0)

export const publishCartCount = (count: number) => {
  if (typeof window === 'undefined') return
  window.dispatchEvent(new CustomEvent<number>(CART_COUNT_EVENT, {
    detail: Math.max(0, Number(count) || 0),
  }))
}
