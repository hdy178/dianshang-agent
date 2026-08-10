<template>
  <view class="checkout-page">
    <view class="checkout-breadcrumb">首页 / 购物车 / <strong>确认订单</strong></view>
    <view class="checkout-heading">
      <view><text class="checkout-title">确认订单</text><text class="checkout-subtitle">核对收货信息与商品明细后提交</text></view>
      <view class="checkout-steps" aria-label="结算进度"><text class="done">1 购物车</text><text class="active">2 确认订单</text><text>3 支付完成</text></view>
    </view>

    <view v-if="loading" class="checkout-state" data-testid="checkout-loading">
      <text class="state-title">正在生成订单确认单</text><text>正在核对库存、优惠与配送信息...</text>
    </view>

    <view v-else-if="loadError" class="checkout-state checkout-error" data-testid="checkout-error">
      <text class="state-title">订单暂时无法确认</text>
      <text>{{ loadError }}</text>
      <view class="state-actions">
        <button class="secondary-button" @click="goToCart">返回购物车处理</button>
        <button class="primary-button" @click="loadData">重新加载</button>
      </view>
      <button data-testid="submit-order" class="submit-order error-submit" role="button" disabled aria-disabled="true">提交订单</button>
    </view>

    <template v-else>
      <section class="checkout-section address-panel">
        <view class="section-header"><text>收货信息</text><button @click="chooseAddress">管理收货地址</button></view>
        <view v-if="hasAddress" class="selected-address" data-testid="selected-address" @click="chooseAddress">
          <text class="address-tag">寄送至</text>
          <view><strong>{{ currentAddress.name }}　{{ currentAddress.phoneNumber }}</strong><text>{{ addressText }}</text></view>
          <text class="default-tag" v-if="currentAddress.defaultStatus === 1">默认地址</text>
        </view>
        <view v-else class="missing-address" data-testid="missing-address" @click="chooseAddress">
          <strong>请先添加收货地址</strong><text>订单提交前必须确认收件人、手机号和详细地址</text>
        </view>
      </section>

      <section class="checkout-section goods-panel">
        <view class="section-header"><text>商品信息</text><small>共 {{ itemQuantity }} 件</small></view>
        <view class="goods-table-head"><text>商品</text><text>单价</text><text>数量</text><text>小计</text></view>
        <view v-for="item in cartPromotionItemList" :key="item.id" class="checkout-item">
          <view class="item-product">
            <image :src="item.productPic || '/static/errorImage.jpg'" mode="aspectFit" />
            <view><strong>{{ item.productName }}</strong><text>{{ formatProductAttr(item.productAttr) || item.productSubTitle }}</text><small>{{ item.promotionMessage || '标准配送服务' }}</small></view>
          </view>
          <text>¥{{ money(item.price) }}</text><text>× {{ item.quantity }}</text><strong>¥{{ money(item.price * item.quantity) }}</strong>
        </view>
      </section>

      <view class="checkout-layout">
        <main class="checkout-main">
          <section class="checkout-section benefit-panel">
            <view class="section-header"><text>优惠与抵扣</text></view>
            <button class="benefit-row" @click="handleToggleMask('show')">
              <span class="benefit-icon coupon-icon">券</span><span><strong>优惠券</strong><small>{{ currCoupon ? currCoupon.name : `${couponList.length} 张可用` }}</small></span><b>{{ currCoupon ? `-¥${money(currCoupon.amount)}` : '选择优惠券' }}</b>
            </button>
            <label class="benefit-row">
              <span class="benefit-icon point-icon">积</span><span><strong>积分抵扣</strong><small>当前可用 {{ memberIntegration }} 积分</small></span>
              <input v-model.number="useIntegration" type="number" min="0" :max="memberIntegration" @input="handleIntegrationInput" />
            </label>
          </section>

          <section class="checkout-section note-panel">
            <view class="section-header"><text>订单备注</text></view>
            <textarea v-model="desc" :maxlength="200" placeholder="选填，请与商家协商一致" />
          </section>
        </main>

        <aside class="order-summary" aria-label="订单金额汇总">
          <h2>金额明细</h2>
          <view><text>商品合计</text><span>¥{{ money(amounts.total) }}</span></view>
          <view><text>运费</text><span>¥{{ money(amounts.freight) }}</span></view>
          <view><text>活动优惠</text><span class="discount">-¥{{ money(amounts.promotion) }}</span></view>
          <view><text>优惠券</text><span class="discount">-¥{{ money(amounts.coupon) }}</span></view>
          <view><text>积分抵扣</text><span class="discount">-¥{{ money(amounts.integration) }}</span></view>
          <view class="payable"><text>应付金额</text><strong>¥{{ money(amounts.payable) }}</strong></view>
          <p v-if="!hasAddress">提交前请添加收货地址</p>
          <button data-testid="submit-order" class="submit-order" role="button" :disabled="!canSubmit || submitting" :aria-disabled="!canSubmit || submitting" @click="handleSubmit">
            {{ submitting ? '正在提交...' : '提交订单' }}
          </button>
        </aside>
      </view>
    </template>

    <view v-if="couponPanelOpen" class="coupon-backdrop" @click="handleToggleMask()">
      <aside class="coupon-drawer" role="dialog" aria-modal="true" aria-label="选择优惠券" @click.stop>
        <view class="coupon-heading"><strong>选择优惠券</strong><button aria-label="关闭" @click="handleToggleMask()">×</button></view>
        <button class="coupon-option" :class="{ selected: currCoupon === null }" @click="handleSelectCoupon(null)"><span>不使用优惠券</span><strong>¥0.00</strong></button>
        <button v-for="item in couponList" :key="item.id" class="coupon-option" :class="{ selected: currCoupon?.id === item.id }" @click="handleSelectCoupon(item)">
          <span><strong>{{ item.name }}</strong><small>有效期至 {{ formatDateTime(item.endTime) }}</small></span><b>-¥{{ money(item.amount) }}</b>
        </button>
        <view v-if="couponList.length === 0" class="coupon-empty">暂无可用优惠券</view>
      </aside>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { generateConfirmOrderAPI, generateOrderAPI } from '@/apis/order'
import { formatDate } from '@/utils/date'
import type { CartPromotionItem, CalcAmount, UmsIntegrationConsumeSetting } from '@/types/order'
import type { SmsCoupon } from '@/types/coupon'
import type { MemberReceiveAddress } from '@/types/address'

const loading = ref(true)
const submitting = ref(false)
const loadError = ref('')
const couponPanelOpen = ref(false)
const desc = ref('')
const couponList = ref<SmsCoupon[]>([])
const memberReceiveAddressList = ref<MemberReceiveAddress[]>([])
const currentAddress = ref<MemberReceiveAddress>({} as MemberReceiveAddress)
const cartPromotionItemList = ref<CartPromotionItem[]>([])
const calcAmount = ref<CalcAmount>({ totalAmount: 0, freightAmount: 0, promotionAmount: 0, payAmount: 0 })
const currCoupon = ref<SmsCoupon | null>(null)
const useIntegration = ref(0)
const integrationConsumeSetting = ref<UmsIntegrationConsumeSetting>({ id: 0, couponStatus: 0, deductionPerAmount: 0, maxPercentPerOrder: 0, useUnit: 0 })
const memberIntegration = ref(0)
const cartIds = ref<number[]>([])
const addressSelectedFromPage = ref(false)

const finite = (value: unknown) => {
  const number = Number(value)
  return Number.isFinite(number) ? Math.max(0, number) : 0
}
const money = (value: unknown) => finite(value).toFixed(2)
const itemQuantity = computed(() => cartPromotionItemList.value.reduce((sum, item) => sum + finite(item.quantity), 0))
const hasAddress = computed(() => {
  const id = Number(currentAddress.value?.id)
  return Number.isSafeInteger(id) && id > 0
})
const addressText = computed(() => [currentAddress.value.province, currentAddress.value.city, currentAddress.value.region, currentAddress.value.detailAddress].filter(Boolean).join(' '))
const integrationDiscount = computed(() => {
  const deduction = finite(integrationConsumeSetting.value?.deductionPerAmount)
  return deduction > 0 && integrationConsumeSetting.value?.couponStatus !== 0 ? finite(useIntegration.value) / deduction : 0
})
const amounts = computed(() => {
  const total = finite(calcAmount.value.totalAmount)
  const freight = finite(calcAmount.value.freightAmount)
  const promotion = finite(calcAmount.value.promotionAmount)
  const coupon = finite(currCoupon.value?.amount)
  const integration = integrationDiscount.value
  return { total, freight, promotion, coupon, integration, payable: Math.max(0, total + freight - promotion - coupon - integration) }
})
const canSubmit = computed(() => !loading.value && !loadError.value && hasAddress.value && cartPromotionItemList.value.length > 0 && cartIds.value.length > 0)

function responseMessage(error: unknown) {
  const message = (error as { data?: { message?: unknown } })?.data?.message
  return typeof message === 'string' && message.trim() ? message.trim() : '订单服务暂时不可用，请返回购物车检查商品后重试'
}

async function loadData() {
  if (cartIds.value.length === 0) {
    loading.value = false
    loadError.value = '未选择需要结算的商品，请返回购物车重新选择'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const { data } = await generateConfirmOrderAPI(cartIds.value)
    const items = Array.isArray(data?.cartPromotionItemList) ? data.cartPromotionItemList : []
    if (items.length === 0) throw { data: { message: '所选商品已失效或不属于当前账号，请返回购物车重新选择' } }
    memberReceiveAddressList.value = data.memberReceiveAddressList || []
    currentAddress.value = getDefaultAddress()
    cartPromotionItemList.value = items
    couponList.value = (data.couponHistoryDetailList || []).map(item => item.coupon).filter(Boolean)
    calcAmount.value = data.calcAmount || { totalAmount: 0, freightAmount: 0, promotionAmount: 0, payAmount: 0 }
    integrationConsumeSetting.value = data.integrationConsumeSetting || integrationConsumeSetting.value
    memberIntegration.value = finite(data.memberIntegration)
  } catch (error) {
    cartPromotionItemList.value = []
    calcAmount.value = { totalAmount: 0, freightAmount: 0, promotionAmount: 0, payAmount: 0 }
    loadError.value = responseMessage(error)
  } finally {
    loading.value = false
  }
}

function setCurrentAddress(address: MemberReceiveAddress) {
  currentAddress.value = address
  addressSelectedFromPage.value = true
}

onShow(() => {
  if (addressSelectedFromPage.value) addressSelectedFromPage.value = false
  else if (memberReceiveAddressList.value.length > 0) currentAddress.value = getDefaultAddress()
})
defineExpose({ setCurrentAddress })

onLoad((option) => {
  try {
    const parsed = option?.cartIds ? JSON.parse(option.cartIds) : []
    cartIds.value = Array.isArray(parsed) ? [...new Set(parsed.map(Number).filter(id => Number.isSafeInteger(id) && id > 0))] : []
  } catch { cartIds.value = [] }
  void loadData()
})

const chooseAddress = () => uni.navigateTo({ url: '/pages/address/address?source=1' })
const goToCart = () => uni.switchTab({ url: '/pages/cart/cart' })
const handleToggleMask = (type?: string) => { couponPanelOpen.value = type === 'show' ? true : false }
const handleSelectCoupon = (coupon: SmsCoupon | null) => { currCoupon.value = coupon; couponPanelOpen.value = false }

async function handleSubmit() {
  if (!canSubmit.value || submitting.value) return
  submitting.value = true
  try {
    const result = await generateOrderAPI({
      payType: 0,
      ...(currCoupon.value ? { couponId: currCoupon.value.id } : {}),
      cartIds: cartIds.value,
      memberReceiveAddressId: currentAddress.value.id,
      useIntegration: Math.floor(finite(useIntegration.value)),
    })
    const orderId = result.data.order.id
    uni.showModal({
      title: '订单创建成功', content: '是否立即前往支付？', confirmText: '去支付', cancelText: '查看订单',
      success: ({ confirm }) => uni.redirectTo({ url: confirm ? `/pages/money/pay?orderId=${orderId}` : '/pages/order/order?state=0' }),
    })
  } catch (error) {
    uni.showToast({ title: responseMessage(error), icon: 'none' })
  } finally { submitting.value = false }
}

function getDefaultAddress() {
  return memberReceiveAddressList.value.find(item => item.defaultStatus === 1) || memberReceiveAddressList.value[0] || ({} as MemberReceiveAddress)
}

function handleIntegrationInput() {
  useIntegration.value = Math.min(memberIntegration.value, Math.max(0, Math.floor(finite(useIntegration.value))))
}

function formatProductAttr(jsonAttr: string) {
  if (!jsonAttr) return ''
  try { return (JSON.parse(jsonAttr) as Array<{ key?: string, value?: string }>).map(attr => `${attr.key || ''}：${attr.value || ''}`).join('；') }
  catch { return jsonAttr }
}

function formatDateTime(time: string) {
  const date = new Date(time)
  return time && !Number.isNaN(date.getTime()) ? formatDate(date, 'yyyy-MM-dd') : 'N/A'
}
</script>

<style scoped lang="scss">
.checkout-page { width: min(1200px, calc(100% - 48px)); min-height: 700px; margin: 20px auto 80px; color: #26282c; }
.checkout-breadcrumb { margin-bottom: 14px; color: #8a8d92; font-size: 12px; }.checkout-breadcrumb strong { color: #34363a; }
.checkout-heading { display: flex; align-items: flex-end; justify-content: space-between; margin-bottom: 22px; }.checkout-title, .checkout-subtitle { display: block; }.checkout-title { font-size: 28px; font-weight: 800; }.checkout-subtitle { margin-top: 6px; color: #85888d; font-size: 12px; }
.checkout-steps { display: flex; gap: 28px; color: #a0a2a6; font-size: 12px; }.checkout-steps text { padding-bottom: 8px; border-bottom: 2px solid #ddd; }.checkout-steps .done { color: #777; }.checkout-steps .active { border-color: #e1251b; color: #e1251b; font-weight: 700; }
.checkout-state { display: grid; place-items: center; min-height: 420px; padding: 40px; border: 1px solid #e2e3e5; background: #fff; color: #7c7f84; text-align: center; }.checkout-state .state-title { color: #292b2f; font-size: 20px; font-weight: 700; }.checkout-error { border-top: 3px solid #e1251b; }.state-actions { display: flex; gap: 10px; margin-top: 20px; }.state-actions button { min-width: 140px; height: 40px; border-radius: 2px; font-size: 13px; }.secondary-button { border: 1px solid #ccc; background: #fff; }.primary-button { border: 1px solid #e1251b; color: #fff; background: #e1251b; }
.error-submit { width: 280px; margin-top: 10px; }
.checkout-section { margin-bottom: 14px; border: 1px solid #e1e2e4; background: #fff; }.section-header { display: flex; align-items: center; justify-content: space-between; height: 52px; padding: 0 20px; border-bottom: 1px solid #ececee; }.section-header > text { font-size: 16px; font-weight: 700; }.section-header button { border: 0; color: #e1251b; background: transparent; font-size: 12px; }.section-header small { color: #888; }
.selected-address, .missing-address { display: flex; align-items: center; gap: 18px; min-height: 94px; margin: 16px 20px; padding: 16px 18px; border: 2px solid #e1251b; cursor: pointer; }.address-tag { padding: 5px 8px; color: #fff; background: #e1251b; font-size: 11px; }.selected-address view { flex: 1; }.selected-address strong, .selected-address view text, .missing-address strong, .missing-address text { display: block; }.selected-address view text, .missing-address text { margin-top: 8px; color: #696c71; font-size: 12px; }.default-tag { color: #e1251b; font-size: 11px; }.missing-address { border-style: dashed; border-color: #bbb; }.missing-address::before { content: '+'; color: #e1251b; font-size: 30px; }
.goods-table-head, .checkout-item { display: grid; grid-template-columns: minmax(0, 1fr) 120px 90px 120px; align-items: center; gap: 16px; padding: 12px 20px; }.goods-table-head { color: #777a7f; background: #f7f7f8; font-size: 12px; }.goods-table-head text:not(:first-child), .checkout-item > text, .checkout-item > strong { text-align: right; }.checkout-item { min-height: 116px; border-top: 1px solid #eee; font-size: 13px; }.item-product { display: flex; align-items: center; gap: 16px; min-width: 0; }.item-product image { flex: 0 0 84px; width: 84px; height: 84px; background: #f7f7f7; }.item-product view { min-width: 0; }.item-product strong, .item-product text, .item-product small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }.item-product text { margin-top: 8px; color: #888; font-size: 12px; }.item-product small { margin-top: 7px; color: #e1251b; font-size: 11px; }.checkout-item > strong { color: #e1251b; }
.checkout-layout { display: grid; grid-template-columns: minmax(0, 1fr) 330px; align-items: start; gap: 16px; }.benefit-row { display: grid; grid-template-columns: 34px minmax(0, 1fr) auto; align-items: center; gap: 12px; width: 100%; min-height: 68px; padding: 10px 20px; border: 0; border-bottom: 1px solid #eee; background: #fff; text-align: left; }.benefit-row:last-child { border-bottom: 0; }.benefit-icon { display: grid; place-items: center; width: 28px; height: 28px; color: #fff; font-size: 11px; }.coupon-icon { background: #ef5a52; }.point-icon { background: #f2a319; }.benefit-row strong, .benefit-row small { display: block; }.benefit-row small { margin-top: 5px; color: #909399; font-size: 11px; }.benefit-row b { color: #e1251b; font-size: 12px; }.benefit-row input { width: 130px; height: 34px; border: 1px solid #d7d8da; text-align: center; }
.note-panel textarea { box-sizing: border-box; width: calc(100% - 40px); height: 88px; margin: 16px 20px; padding: 12px; border: 1px solid #ddd; font-size: 13px; }
.order-summary { position: sticky; top: 168px; padding: 20px; border: 1px solid #dfe0e2; background: #fff; }.order-summary h2 { margin: 0 0 18px; font-size: 17px; }.order-summary > view { display: flex; justify-content: space-between; margin: 13px 0; color: #686b70; font-size: 12px; }.order-summary .discount { color: #e1251b; }.order-summary .payable { align-items: baseline; margin-top: 20px; padding-top: 18px; border-top: 1px solid #ddd; color: #333; }.payable strong { color: #e1251b; font-size: 25px; }.order-summary p { color: #c5423b; font-size: 11px; }.submit-order { width: 100%; height: 46px; margin-top: 16px; border: 0; border-radius: 2px; color: #fff; background: #e1251b; font-weight: 700; }.submit-order:disabled { background: #c9c9ca; }
.coupon-backdrop { position: fixed; inset: 0; z-index: 950; background: rgba(20,22,25,.42); }.coupon-drawer { position: absolute; top: 0; right: 0; bottom: 0; width: min(430px, 100vw); padding: 20px; overflow-y: auto; background: #f6f7f8; }.coupon-heading { display: flex; align-items: center; justify-content: space-between; margin-bottom: 18px; }.coupon-heading strong { font-size: 19px; }.coupon-heading button { width: 34px; height: 34px; border: 0; background: transparent; font-size: 26px; }.coupon-option { display: flex; align-items: center; justify-content: space-between; width: 100%; min-height: 76px; margin-bottom: 10px; padding: 14px; border: 1px solid #ddd; background: #fff; text-align: left; }.coupon-option.selected { border-color: #e1251b; }.coupon-option span strong, .coupon-option span small { display: block; }.coupon-option span small { margin-top: 6px; color: #888; font-size: 11px; }.coupon-option b, .coupon-option > strong { color: #e1251b; }.coupon-empty { padding: 80px 0; color: #999; text-align: center; }
@media (max-width: 767px) { .checkout-page { width: calc(100% - 24px); margin-top: 14px; }.checkout-heading { align-items: flex-start; flex-direction: column; gap: 14px; }.checkout-steps { width: 100%; gap: 12px; justify-content: space-between; }.goods-table-head { display: none; }.checkout-item { grid-template-columns: minmax(0, 1fr) auto; }.checkout-item > text { display: none; }.checkout-layout { grid-template-columns: 1fr; }.order-summary { position: static; }.selected-address { align-items: flex-start; }.default-tag { display: none; } }
</style>
