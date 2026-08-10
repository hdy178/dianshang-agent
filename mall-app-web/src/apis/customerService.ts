import { http } from '@/utils/http'

export type ServiceConversation = {
  id: number
  shopId: number
  memberId: number
  shopName: string
  sourceType: string
  sourceId?: number
  channel: string
  status: string
  priority: number
  subject: string
  agentSummary?: string
  queuedAt: string
  acceptedAt?: string
  closedAt?: string
  updatedAt: string
}

export type ServiceMessage = {
  id: number
  conversationId: number
  senderType: string
  senderMemberId?: number
  contentType: string
  content: string
  attachmentUrl?: string
  clientMessageId: string
  createdAt: string
}

export const getServiceQueueAPI = (shopId: number) => http<ServiceConversation[]>({
  method: 'GET', url: `/customer-service/shops/${shopId}/queue`,
})
export const acceptServiceConversationAPI = (conversationId: number) => http<ServiceConversation>({
  method: 'POST', url: `/customer-service/conversations/${conversationId}/accept`, data: {},
})
export const getServiceMessagesAPI = (conversationId: number) => http<ServiceMessage[]>({
  method: 'GET', url: `/customer-service/conversations/${conversationId}/messages`,
})
export const sendServiceMessageAPI = (conversationId: number, content: string) => http<ServiceMessage>({
  method: 'POST',
  url: `/customer-service/conversations/${conversationId}/messages`,
  data: {
    contentType: 'TEXT',
    content,
    clientMessageId: `web-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`,
  },
})
export const closeServiceConversationAPI = (conversationId: number, reason: string) => http<ServiceConversation>({
  method: 'POST', url: `/customer-service/conversations/${conversationId}/close`, data: { reason },
})
