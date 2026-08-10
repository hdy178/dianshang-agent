import { http } from '@/utils/http'

export type MerchantShop = {
  id: number
  name: string
  shopCode: string
  logoUrl?: string
  bannerUrl?: string
  description?: string
  status: string
  role: string
  rating: number
}

export type MerchantProduct = {
  id: number
  shopId: number
  name: string
  merchantSku: string
  imageUrl: string
  subTitle?: string
  price: number
  originalPrice: number
  stock: number
  lowStock: number
  skuId: number
  listingStatus: string
  publishStatus: number
  updatedAt: string
}

export type MerchantOrder = {
  orderId: number
  orderSn: string
  memberUsername: string
  payAmount: number
  fulfillmentStatus: string
  receiverName: string
  receiverPhone: string
  deliveryCompany?: string
  deliverySn?: string
  createdAt: string
}

export type MerchantStatement = {
  id: number
  statementNo: string
  periodStart: string
  periodEnd: string
  grossAmount: number
  commissionAmount: number
  refundAmount: number
  settlementAmount: number
  status: string
}

export const getMerchantShopsAPI = () => http<MerchantShop[]>({ method: 'GET', url: '/merchant/shops' })
export const getMerchantProductsAPI = (shopId: number) => http<MerchantProduct[]>({
  method: 'GET', url: `/merchant/shops/${shopId}/products`,
})
export const getMerchantOrdersAPI = (shopId: number) => http<MerchantOrder[]>({
  method: 'GET', url: `/merchant/shops/${shopId}/orders`,
})
export const getMerchantStatementsAPI = (shopId: number) => http<MerchantStatement[]>({
  method: 'GET', url: `/merchant/shops/${shopId}/statements`,
})
export const updateMerchantOrderAPI = (
  shopId: number,
  orderId: number,
  data: { fulfillmentStatus: string; merchantNote?: string; deliveryCompany?: string; deliverySn?: string },
) => http<MerchantOrder>({ method: 'PUT', url: `/merchant/shops/${shopId}/orders/${orderId}/status`, data })
