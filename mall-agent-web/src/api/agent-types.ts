import { z } from 'zod'

const safeInteger = z.number().int().finite().safe()
export const positiveIdSchema = safeInteger.positive()
const nonNegativeInteger = safeInteger.nonnegative()
const instant = z.iso.datetime({ offset: true })
const safeText = (maximum: number) => z.string().min(1).max(maximum)
  .refine(value => !/[\u0000-\u001F\u007F-\u009F]/u.test(value), 'control characters are not allowed')
  .refine(value => !/<\/?[A-Za-z][^>]*>/u.test(value), 'HTML is not allowed')
const safeImageUrl = z.string().max(500).refine(value => {
  if (value.startsWith('/') && !value.startsWith('//')) return true
  try { return ['http:', 'https:'].includes(new URL(value).protocol) }
  catch { return false }
}, 'image URL must be same-origin relative, HTTP, or HTTPS')

export const createConversationRequestSchema = z.object({
  title: z.string().trim().min(1).max(120),
}).strict()

export const sendMessageRequestSchema = z.object({
  content: z.string().min(1).max(2000).refine(value => value.trim().length > 0),
}).strict()

export const productCardSchema = z.object({
  productId: positiveIdSchema,
  skuId: positiveIdSchema.nullable().optional(),
  name: safeText(200),
  subtitle: safeText(300).nullable().optional(),
  imageUrl: safeImageUrl.nullable().optional(),
  price: z.number().finite().nonnegative().nullable().optional(),
  stock: nonNegativeInteger.nullable().optional(),
  inStock: z.boolean().nullable().optional(),
}).strict()

const comparisonValueSchema = z.union([
  safeText(200), z.number().finite().nonnegative(), z.boolean(),
])

export const productComparisonSchema = z.object({
  schemaVersion: z.literal('v1'),
  products: z.array(z.object({
    productId: positiveIdSchema,
    name: safeText(200),
    price: z.number().finite().nonnegative().nullable().optional(),
    inStock: z.boolean(),
  }).strict()).max(4),
  dimensions: z.array(safeText(64)).max(10),
  rows: z.array(z.object({
    dimension: safeText(64),
    values: z.array(z.object({
      productId: positiveIdSchema,
      value: comparisonValueSchema,
    }).strict()).max(4),
  }).strict()).max(10),
  missingProductIds: z.array(positiveIdSchema).max(8),
  observedAt: instant,
  summary: safeText(300),
}).strict()

export const agentActionTypeSchema = z.enum(['ADD_TO_CART', 'CREATE_ORDER', 'HUMAN_HANDOFF'])
export type AgentActionType = z.infer<typeof agentActionTypeSchema>

export const pendingCartActionSchema = z.object({
  pendingActionId: positiveIdSchema,
  productId: positiveIdSchema.nullable().optional(),
  skuId: positiveIdSchema.nullable().optional(),
  quantity: nonNegativeInteger.positive().max(5).nullable().optional(),
  actionType: agentActionTypeSchema,
  status: z.literal('PENDING'),
  expiresAt: instant,
  displayName: safeText(200).nullable().optional(),
}).strict().superRefine((value, context) => {
  if (value.actionType === 'ADD_TO_CART'
    && (value.productId == null || value.skuId == null || value.quantity == null)) {
    context.addIssue({ code: 'custom', path: ['productId'], message: 'cart actions require product and quantity' })
  }
})

export const tokenUsageSchema = z.object({
  inputCount: nonNegativeInteger,
  outputCount: nonNegativeInteger,
  totalCount: nonNegativeInteger,
  cachedCount: nonNegativeInteger.nullable().optional(),
}).strict()

const commonEvent = {
  sequence: nonNegativeInteger,
  traceId: z.string().min(1).max(128),
  conversationId: positiveIdSchema,
  messageId: positiveIdSchema,
  occurredAt: instant,
}

export const agentSseEventSchema = z.discriminatedUnion('type', [
  z.object({ type: z.literal('message.started'), ...commonEvent, status: z.literal('STARTED') }).strict(),
  z.object({ type: z.literal('message.delta'), ...commonEvent, delta: z.string().min(1).max(16_384) }).strict(),
  z.object({
    type: z.literal('tool.started'), ...commonEvent, toolName: safeText(80),
    toolCallId: positiveIdSchema, toolStatus: z.literal('STARTED'),
  }).strict(),
  z.object({
    type: z.literal('tool.completed'), ...commonEvent, toolName: safeText(80),
    toolCallId: positiveIdSchema, toolStatus: z.literal('COMPLETED'),
    durationMs: nonNegativeInteger, resultCount: nonNegativeInteger,
  }).strict(),
  z.object({
    type: z.literal('tool.failed'), ...commonEvent, toolName: safeText(80),
    toolCallId: positiveIdSchema, toolStatus: z.literal('FAILED'),
    durationMs: nonNegativeInteger, errorCode: safeText(80),
  }).strict(),
  z.object({
    type: z.literal('artifact.product-cards'), ...commonEvent,
    artifactType: z.literal('product-cards'), artifactId: safeText(128).nullable().optional(),
    products: z.array(productCardSchema).max(20),
  }).strict(),
  z.object({
    type: z.literal('artifact.comparison'), ...commonEvent,
    artifactType: z.literal('comparison'), artifactId: safeText(128).nullable().optional(),
    comparison: productComparisonSchema,
  }).strict(),
  z.object({ type: z.literal('action.required'), ...commonEvent, action: pendingCartActionSchema }).strict(),
  z.object({
    type: z.literal('message.completed'), ...commonEvent, status: z.literal('COMPLETED'),
    latencyMs: nonNegativeInteger, usage: tokenUsageSchema.nullable().optional(),
  }).strict(),
  z.object({
    type: z.literal('message.failed'), ...commonEvent, status: z.literal('FAILED'),
    errorCode: safeText(80),
  }).strict(),
])

export type AgentSseEvent = z.infer<typeof agentSseEventSchema>
export type ProductCard = z.infer<typeof productCardSchema>
export type ProductComparison = z.infer<typeof productComparisonSchema>
export type PendingCartAction = z.infer<typeof pendingCartActionSchema>
export type TokenUsage = z.infer<typeof tokenUsageSchema>

export const conversationSummarySchema = z.object({
  id: positiveIdSchema,
  title: safeText(120),
  status: safeText(40),
  modelMode: safeText(80),
  lastActiveAt: instant,
  createdAt: instant,
  updatedAt: instant,
}).strict()

export const structuredContentSchema = z.object({
  schemaVersion: z.literal('v1'),
  artifacts: z.array(z.discriminatedUnion('artifactType', [
    z.object({ artifactType: z.literal('product-cards'), products: z.array(productCardSchema).max(20) }).strict(),
    z.object({ artifactType: z.literal('comparison'), comparison: productComparisonSchema }).strict(),
  ])).max(20),
  actions: z.array(pendingCartActionSchema).max(20),
}).strict()

export const messageSchema = z.object({
  id: positiveIdSchema,
  role: z.enum(['USER', 'ASSISTANT', 'SYSTEM', 'TOOL']),
  content: z.string().max(100_000),
  structuredContent: structuredContentSchema.nullable().optional(),
  promptVersion: safeText(80).nullable().optional(),
  model: safeText(120).nullable().optional(),
  inputTokens: nonNegativeInteger.nullable().optional(),
  outputTokens: nonNegativeInteger.nullable().optional(),
  firstTokenMs: nonNegativeInteger.nullable().optional(),
  totalLatencyMs: nonNegativeInteger.nullable().optional(),
  errorCode: safeText(80).nullable().optional(),
  createdAt: instant,
}).strict()

export const conversationPageSchema = z.object({
  items: z.array(conversationSummarySchema),
  page: nonNegativeInteger,
  size: nonNegativeInteger.positive().max(50),
  hasNext: z.boolean(),
}).strict()

export const conversationDetailSchema = conversationSummarySchema.extend({
  messages: z.array(messageSchema),
}).strict()

export const actionConfirmationSchema = z.object({
  actionId: positiveIdSchema,
  cartItemId: positiveIdSchema.nullable().optional(),
  quantity: nonNegativeInteger.optional(),
  actionType: agentActionTypeSchema.optional(),
  status: safeText(40).optional(),
  resultType: safeText(80).nullable().optional(),
  resultId: positiveIdSchema.nullable().optional(),
  replayed: z.boolean(),
}).strict().superRefine((value, context) => {
  if (!value.replayed && (!value.actionType || value.actionType === 'ADD_TO_CART')
    && (value.quantity ?? 0) === 0) {
    context.addIssue({
      code: 'custom',
      path: ['quantity'],
      message: 'non-replayed confirmations must contain a positive quantity',
    })
  }
})

export const agentErrorEnvelopeSchema = z.object({
  code: safeText(80), message: z.string().max(500), traceId: z.string().min(1).max(128),
}).strict()

export const commonErrorEnvelopeSchema = z.object({
  code: safeInteger, message: z.string().max(500), data: z.unknown().nullable(),
}).strict()

export function commonSuccessEnvelope<T extends z.ZodType>(data: T) {
  return z.object({ code: z.literal(200), message: z.string().max(500), data }).strict()
}

export type ConversationSummary = z.infer<typeof conversationSummarySchema>
export type ConversationPage = z.infer<typeof conversationPageSchema>
export type ConversationDetail = z.infer<typeof conversationDetailSchema>
export type ActionConfirmation = z.infer<typeof actionConfirmationSchema>
