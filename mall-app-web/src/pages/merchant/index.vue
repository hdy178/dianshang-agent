<template>
  <view class="merchant-page">
    <view class="merchant-heading">
      <view>
        <text class="eyebrow">商家工作台</text>
        <text class="page-title">店铺经营中心</text>
        <text class="page-note">商品、订单、结算与店铺客服统一管理</text>
      </view>
      <picker v-if="shops.length" :range="shops" range-key="name" @change="changeShop">
        <view class="shop-picker">{{ activeShop?.name }} <text>⌄</text></view>
      </picker>
    </view>

    <view v-if="loading" class="state-panel">正在加载店铺数据...</view>
    <view v-else-if="!activeShop" class="state-panel">
      <text class="state-title">暂无可管理店铺</text>
      <text>完成商家入驻审核后，店铺会显示在这里。</text>
    </view>
    <template v-else>
      <view class="metric-grid">
        <view><text>在售商品</text><strong>{{ publishedProducts }}</strong><small>共 {{ products.length }} 件</small></view>
        <view><text>待处理订单</text><strong>{{ pendingOrders }}</strong><small>需要及时履约</small></view>
        <view><text>库存预警</text><strong>{{ lowStockProducts }}</strong><small>低于安全库存</small></view>
        <view><text>待结算金额</text><strong>¥{{ settlementTotal.toFixed(2) }}</strong><small>以账单为准</small></view>
      </view>

      <view class="workspace">
        <aside class="workspace-nav">
          <button v-for="item in tabs" :key="item.key" :class="{ active: tab === item.key }" @click="tab = item.key">
            <text class="nav-symbol">{{ item.symbol }}</text><text>{{ item.label }}</text>
          </button>
          <button class="service-entry" @click="openService"><text class="nav-symbol">客</text><text>店铺客服</text></button>
        </aside>

        <main class="workspace-main">
          <view v-if="tab === 'products'" class="data-section">
            <view class="section-heading"><text>商品管理</text><small>{{ activeShop.name }}</small></view>
            <view class="data-table product-table">
              <view class="table-head"><text>商品</text><text>商家 SKU</text><text>价格</text><text>库存</text><text>状态</text></view>
              <view v-for="product in products" :key="product.id" class="table-row">
                <view class="product-cell"><image :src="product.imageUrl" mode="aspectFit" /><view><strong>{{ product.name }}</strong><small>{{ product.subTitle || '暂无副标题' }}</small></view></view>
                <text>{{ product.merchantSku }}</text><text class="price">¥{{ product.price }}</text>
                <text :class="{ warning: product.stock <= product.lowStock }">{{ product.stock }}</text>
                <text class="status">{{ product.listingStatus }}</text>
              </view>
              <view v-if="!products.length" class="empty-row">暂无商品</view>
            </view>
          </view>

          <view v-else-if="tab === 'orders'" class="data-section">
            <view class="section-heading"><text>订单履约</text><small>{{ orders.length }} 笔订单</small></view>
            <view class="order-list">
              <view v-for="order in orders" :key="order.orderId" class="order-row">
                <view><strong>{{ order.orderSn }}</strong><small>{{ order.createdAt }}</small></view>
                <view><text>{{ order.receiverName }}</text><small>{{ order.receiverPhone }}</small></view>
                <strong class="price">¥{{ order.payAmount }}</strong>
                <text class="status">{{ order.fulfillmentStatus }}</text>
                <button v-if="order.fulfillmentStatus === 'PAID'" @click="markPicking(order)">开始拣货</button>
                <button v-else-if="order.fulfillmentStatus === 'PICKING'" @click="markShipped(order)">确认发货</button>
                <text v-else class="muted">已处理</text>
              </view>
              <view v-if="!orders.length" class="empty-row">暂无订单</view>
            </view>
          </view>

          <view v-else class="data-section">
            <view class="section-heading"><text>财务结算</text><small>账期与平台服务费</small></view>
            <view class="data-table statement-table">
              <view class="table-head"><text>账单号</text><text>账期</text><text>交易总额</text><text>退款</text><text>结算金额</text><text>状态</text></view>
              <view v-for="statement in statements" :key="statement.id" class="table-row">
                <strong>{{ statement.statementNo }}</strong><text>{{ statement.periodStart }} 至 {{ statement.periodEnd }}</text>
                <text>¥{{ statement.grossAmount }}</text><text>¥{{ statement.refundAmount }}</text>
                <strong class="price">¥{{ statement.settlementAmount }}</strong><text class="status">{{ statement.status }}</text>
              </view>
              <view v-if="!statements.length" class="empty-row">暂无结算账单</view>
            </view>
          </view>
        </main>
      </view>
    </template>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  getMerchantOrdersAPI, getMerchantProductsAPI, getMerchantShopsAPI, getMerchantStatementsAPI,
  updateMerchantOrderAPI,
  type MerchantOrder, type MerchantProduct, type MerchantShop, type MerchantStatement,
} from '@/apis/merchant'

const loading = ref(true)
const tab = ref<'products' | 'orders' | 'statements'>('products')
const shops = ref<MerchantShop[]>([])
const activeShop = ref<MerchantShop | null>(null)
const products = ref<MerchantProduct[]>([])
const orders = ref<MerchantOrder[]>([])
const statements = ref<MerchantStatement[]>([])
const tabs = [
  { key: 'products' as const, label: '商品管理', symbol: '品' },
  { key: 'orders' as const, label: '订单履约', symbol: '单' },
  { key: 'statements' as const, label: '财务结算', symbol: '账' },
]

const publishedProducts = computed(() => products.value.filter(item => item.listingStatus === 'PUBLISHED').length)
const pendingOrders = computed(() => orders.value.filter(item => ['PAID', 'PICKING'].includes(item.fulfillmentStatus)).length)
const lowStockProducts = computed(() => products.value.filter(item => item.stock <= item.lowStock).length)
const settlementTotal = computed(() => statements.value.filter(item => item.status !== 'PAID')
  .reduce((total, item) => total + Number(item.settlementAmount || 0), 0))

async function loadShop(shop: MerchantShop) {
  activeShop.value = shop
  loading.value = true
  try {
    const [productResult, orderResult, statementResult] = await Promise.all([
      getMerchantProductsAPI(shop.id), getMerchantOrdersAPI(shop.id), getMerchantStatementsAPI(shop.id),
    ])
    products.value = productResult.data
    orders.value = orderResult.data
    statements.value = statementResult.data
  } finally {
    loading.value = false
  }
}

async function load() {
  loading.value = true
  try {
    const result = await getMerchantShopsAPI()
    shops.value = result.data
    const selected = activeShop.value
      ? shops.value.find(shop => shop.id === activeShop.value?.id)
      : shops.value[0]
    if (selected) await loadShop(selected)
    else loading.value = false
  } catch {
    loading.value = false
  }
}

function changeShop(event: { detail: { value: string } }) {
  const shop = shops.value[Number(event.detail.value)]
  if (shop) void loadShop(shop)
}

async function updateOrder(order: MerchantOrder, fulfillmentStatus: string, shipping = false) {
  if (!activeShop.value) return
  const result = await updateMerchantOrderAPI(activeShop.value.id, order.orderId, {
    fulfillmentStatus,
    merchantNote: shipping ? '商家工作台确认发货' : '商家工作台开始拣货',
    ...(shipping ? { deliveryCompany: 'Mall 物流', deliverySn: `MALL${Date.now()}` } : {}),
  })
  orders.value = orders.value.map(item => item.orderId === order.orderId ? result.data : item)
  uni.showToast({ title: shipping ? '已确认发货' : '已开始拣货', icon: 'success' })
}

const markPicking = (order: MerchantOrder) => updateOrder(order, 'PICKING')
const markShipped = (order: MerchantOrder) => updateOrder(order, 'SHIPPED', true)
const openService = () => activeShop.value && uni.navigateTo({ url: `/pages/service/conversation?shopId=${activeShop.value.id}` })

onShow(() => { void load() })
</script>

<style scoped lang="scss">
.merchant-page { min-height: 100vh; padding: 24px max(24px, calc((100vw - 1200px) / 2)) 70px; color: #24262a; background: #f5f6f8; }
.merchant-heading { display: flex; align-items: flex-end; justify-content: space-between; margin-bottom: 18px; }
.eyebrow, .page-title, .page-note { display: block; }
.eyebrow { color: #e1251b; font-size: 12px; font-weight: 700; }
.page-title { margin-top: 5px; font-size: 28px; font-weight: 800; }
.page-note { margin-top: 7px; color: #777; font-size: 13px; }
.shop-picker { min-width: 220px; padding: 12px 16px; border: 1px solid #ddd; background: #fff; font-size: 14px; }
.shop-picker text { float: right; color: #888; }
.state-panel { display: grid; place-items: center; min-height: 420px; border: 1px solid #e3e4e6; background: #fff; color: #777; }
.state-title { display: block; margin-bottom: 8px; color: #333; font-size: 18px; font-weight: 700; }
.metric-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-bottom: 16px; }
.metric-grid > view { padding: 18px 20px; border: 1px solid #e3e4e6; background: #fff; }
.metric-grid text, .metric-grid small, .metric-grid strong { display: block; }
.metric-grid text { color: #696d73; font-size: 12px; }.metric-grid strong { margin: 8px 0 3px; font-size: 26px; }.metric-grid small { color: #999; font-size: 11px; }
.workspace { display: grid; grid-template-columns: 180px minmax(0, 1fr); min-height: 560px; border: 1px solid #e1e2e4; background: #fff; }
.workspace-nav { padding: 12px 0; border-right: 1px solid #e7e8ea; background: #fafafa; }
.workspace-nav button { display: flex; align-items: center; gap: 10px; width: 100%; height: 46px; padding: 0 18px; border: 0; border-radius: 0; color: #555; background: transparent; text-align: left; font-size: 13px; }
.workspace-nav button.active { color: #e1251b; background: #fff; font-weight: 700; }.workspace-nav .service-entry { margin-top: 14px; border-top: 1px solid #eee; }
.nav-symbol { display: grid; place-items: center; width: 24px; height: 24px; border: 1px solid #bbb; font-size: 11px; }.active .nav-symbol { border-color: #e1251b; }
.workspace-main { min-width: 0; padding: 22px; }.section-heading { display: flex; align-items: baseline; justify-content: space-between; margin-bottom: 14px; }.section-heading > text { font-size: 18px; font-weight: 700; }.section-heading small { color: #888; }
.table-head, .table-row { display: grid; align-items: center; gap: 12px; padding: 12px 14px; border-bottom: 1px solid #eee; font-size: 12px; }.table-head { color: #777; background: #f7f7f7; font-weight: 700; }
.product-table .table-head, .product-table .table-row { grid-template-columns: minmax(260px, 2fr) 1fr .7fr .5fr .7fr; }.statement-table .table-head, .statement-table .table-row { grid-template-columns: 1fr 1.5fr .8fr .7fr .9fr .7fr; }
.product-cell { display: flex; align-items: center; gap: 12px; min-width: 0; }.product-cell image { flex: 0 0 52px; width: 52px; height: 52px; background: #f5f5f5; }.product-cell strong, .product-cell small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }.product-cell small { margin-top: 5px; color: #999; }
.price { color: #e1251b; }.warning { color: #d88900; font-weight: 700; }.status { color: #3a6f52; font-weight: 700; }.muted { color: #aaa; }.empty-row { padding: 80px 0; color: #999; text-align: center; }
.order-row { display: grid; grid-template-columns: 1.5fr 1fr .7fr .8fr .8fr; align-items: center; gap: 14px; padding: 16px 14px; border-bottom: 1px solid #eee; font-size: 12px; }.order-row strong, .order-row small { display: block; }.order-row small { margin-top: 5px; color: #999; }.order-row button { height: 34px; border: 1px solid #e1251b; border-radius: 2px; color: #e1251b; background: #fff; font-size: 12px; }
@media (max-width: 900px) { .metric-grid { grid-template-columns: 1fr 1fr; }.workspace { grid-template-columns: 1fr; }.workspace-nav { display: flex; overflow-x: auto; border-right: 0; border-bottom: 1px solid #eee; }.workspace-nav button { min-width: 130px; }.table-head { display: none; }.product-table .table-row, .statement-table .table-row, .order-row { grid-template-columns: 1fr 1fr; }.merchant-heading { align-items: flex-start; flex-direction: column; gap: 14px; }.shop-picker { min-width: 260px; } }
</style>
