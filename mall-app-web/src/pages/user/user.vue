<template>
  <view class="container member-page">
    <view class="member-workspace">
      <aside class="member-sidebar">
        <view class="profile-block">
          <image class="portrait" :src="memberInfo?.icon || '/static/missing-face.png'" mode="aspectFill" />
          <view class="profile-copy">
            <text class="profile-name">{{ displayName }}</text>
            <text class="profile-tier">{{ hasLogin ? '商城会员' : '尚未登录' }}</text>
          </view>
        </view>
        <nav class="account-nav" aria-label="会员中心导航">
          <button class="account-nav-item active"><text class="yticon icon-shouye"></text><text>账户首页</text></button>
          <button class="account-nav-item" @click="handleNavTo('/pages/order/order?state=0')"><text class="yticon icon-daifukuan"></text><text>订单管理</text></button>
          <button class="account-nav-item" @click="handleNavTo('/pages/address/address')"><text class="yticon icon-dizhi"></text><text>收货地址</text></button>
          <button class="account-nav-item" @click="handleNavTo('/pages/user/productCollection')"><text class="yticon icon-shoucang"></text><text>商品收藏</text></button>
          <button class="account-nav-item" @click="handleNavTo('/pages/coupon/couponList')"><text class="yticon icon-gift"></text><text>优惠券</text></button>
          <button class="account-nav-item" @click="handleNavTo('/pages/set/set')"><text class="yticon icon-shezhi1"></text><text>账户设置</text></button>
        </nav>
        <view class="sidebar-help"><text>需要选购建议？</text><button @click="handleAgent">咨询 AI 导购</button></view>
      </aside>

      <main class="member-content">
        <view class="welcome-row">
          <view><text class="page-eyebrow">MEMBER CENTER</text><text class="page-title">{{ hasLogin ? `${displayName}，欢迎回来` : '欢迎来到会员中心' }}</text></view>
          <button v-if="!hasLogin" class="outline-button" @click="handleNavTo('/pages/public/login')">登录 / 注册</button>
          <button v-else class="outline-button" @click="handleNavTo('/pages/set/set')">账户设置</button>
        </view>

        <section class="account-overview panel">
          <view class="section-heading"><view><text class="section-title">账户概览</text><text class="section-note">会员权益与资产</text></view><button class="section-link" @click="handleNavTo('/pages/coupon/couponList')">查看优惠券 ›</button></view>
          <view class="asset-grid">
            <button class="asset-item" @click="handleNavTo('/pages/coupon/couponList')"><text class="asset-value">{{ memberInfo?.integration ?? '--' }}</text><text class="asset-label">可用积分</text></button>
            <view class="asset-item"><text class="asset-value">{{ memberInfo?.growth ?? '--' }}</text><text class="asset-label">成长值</text></view>
            <button class="asset-item" @click="handleNavTo('/pages/coupon/couponList')"><text class="asset-value">{{ couponCount ?? '--' }}</text><text class="asset-label">优惠券</text></button>
            <view class="asset-item"><text class="asset-value account-status">{{ hasLogin ? '正常' : '未登录' }}</text><text class="asset-label">账户状态</text></view>
          </view>
        </section>

        <section class="order-dashboard panel">
          <view class="section-heading"><view><text class="section-title">我的订单</text><text class="section-note">查看交易与履约进度</text></view><button class="section-link" @click="handleNavTo('/pages/order/order?state=0')">全部订单 ›</button></view>
          <view class="order-status-grid">
            <button v-for="item in orderEntries" :key="item.label" class="order-status" @click="handleNavTo(item.route)">
              <view class="order-icon"><text class="yticon" :class="item.icon"></text><text v-if="item.count !== null" class="order-badge">{{ item.count }}</text></view>
              <text class="order-label">{{ item.label }}</text>
              <text class="order-description">{{ item.description }}</text>
            </button>
          </view>
        </section>

        <section class="services-section">
          <view class="section-heading standalone"><view><text class="section-title">常用服务</text><text class="section-note">快捷管理您的商城资料与互动记录</text></view></view>
          <view class="service-grid">
            <button v-for="service in services" :key="service.title" class="service-item" @click="openService(service)">
              <text class="service-icon yticon" :class="service.icon"></text>
              <view class="service-copy"><text class="service-title">{{ service.title }}</text><text class="service-note">{{ service.note }}</text></view>
              <text class="service-arrow">›</text>
            </button>
          </view>
        </section>

        <section class="agent-service-band">
          <view class="agent-symbol">AI</view>
          <view class="agent-copy"><text>智能导购随时在线</text><text>从商品推荐到购物车、结算确认和订单创建，全程在商城内完成。</text></view>
          <button @click="handleAgent">开始咨询</button>
        </section>
      </main>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { onNavigationBarButtonTap, onShow } from '@dcloudio/uni-app'
import { getMemberCouponListAPI } from '@/apis/coupon'
import { getOrderListAPI } from '@/apis/order'
import { useMemberStore } from '@/stores/member'

const memberStore = useMemberStore()
const hasLogin = computed(() => !!memberStore.memberInfo)
const memberInfo = computed(() => memberStore.memberInfo)
const displayName = computed(() => memberInfo.value?.nickname || memberInfo.value?.username || '游客')
const couponCount = ref<number | null>(null)
const orderCounts = ref<Record<number, number | null>>({ 0: null, 2: null, 3: null })

const orderEntries = computed(() => [
  { label: '待付款', description: '及时支付避免订单关闭', icon: 'icon-daifukuan', count: orderCounts.value[0], route: '/pages/order/order?state=1' },
  { label: '待收货', description: '查看物流与确认收货', icon: 'icon-yishouhuo', count: orderCounts.value[2], route: '/pages/order/order?state=2' },
  { label: '已完成', description: '查看已完成的交易', icon: 'icon-pingjia', count: orderCounts.value[3], route: '/pages/order/order?state=3' },
  { label: '退款 / 售后', description: '处理退货与售后申请', icon: 'icon-shouhoutuikuan', count: null, route: '/pages/order/order?state=0' },
])

type ServiceEntry = { title: string; note: string; icon: string; route?: string; agent?: boolean }
const services: ServiceEntry[] = [
  { title: '智能导购', note: '咨询商品并协助完成下单', icon: 'icon-search', agent: true },
  { title: '地址管理', note: '维护收货人和配送地址', icon: 'icon-dizhi', route: '/pages/address/address' },
  { title: '浏览足迹', note: '找回最近查看过的商品', icon: 'icon-lishijilu', route: '/pages/user/readHistory' },
  { title: '品牌关注', note: '查看已关注的品牌动态', icon: 'icon-shoucang', route: '/pages/user/brandAttention' },
  { title: '商品收藏', note: '管理收藏和心愿商品', icon: 'icon-shoucang_xuanzhongzhuangtai', route: '/pages/user/productCollection' },
  { title: '账户设置', note: '维护个人资料与账号安全', icon: 'icon-shezhi1', route: '/pages/set/set' },
]

const loadData = async () => {
  if (!hasLogin.value) {
    couponCount.value = null
    orderCounts.value = { 0: null, 2: null, 3: null }
    return
  }
  const [coupons, ...orders] = await Promise.allSettled([
    getMemberCouponListAPI(0),
    ...[0, 2, 3].map(status => getOrderListAPI({ status, pageNum: 1, pageSize: 1 })),
  ])
  couponCount.value = coupons.status === 'fulfilled' ? coupons.value.data?.length ?? 0 : null
  const nextCounts: Record<number, number | null> = { 0: null, 2: null, 3: null }
  ;[0, 2, 3].forEach((status, index) => {
    const result = orders[index]
    nextCounts[status] = result?.status === 'fulfilled' ? result.value.data?.total ?? 0 : null
  })
  orderCounts.value = nextCounts
}

onShow(loadData)

const handleNavTo = (requestedUrl: string) => {
  const url = hasLogin.value || requestedUrl.includes('/public/login') ? requestedUrl : '/pages/public/login'
  uni.navigateTo({ url })
}

const handleAgent = () => {
  if (!hasLogin.value) {
    handleNavTo('/pages/public/login')
    return
  }
  // #ifdef H5
  window.dispatchEvent(new CustomEvent('mall:agent-open'))
  // #endif
  // #ifndef H5
  uni.navigateTo({ url: '/pages/agent/agent' })
  // #endif
}

const openService = (service: ServiceEntry) => {
  if (service.agent) handleAgent()
  else if (service.route) handleNavTo(service.route)
}

onNavigationBarButtonTap((event: { index: number }) => {
  if (event.index === 0) handleNavTo('/pages/set/set')
  else uni.navigateTo({ url: '/pages/notice/notice' })
})
</script>

<style lang="scss" scoped>
.member-page { min-height: 100vh; background: #f4f5f7; color: #25272b; }
.member-workspace { display: grid; grid-template-columns: 220px minmax(0, 1fr); gap: 22px; width: min(1200px, calc(100% - 48px)); margin: 0 auto; padding: 28px 0 54px; }
.member-sidebar { align-self: start; overflow: hidden; background: #fff; border: 1px solid #e2e3e5; border-radius: 6px; }
.profile-block { display: flex; align-items: center; gap: 12px; padding: 24px 20px; border-bottom: 1px solid #ececec; }
.portrait { flex: 0 0 56px; width: 56px; height: 56px; border: 2px solid #fff; border-radius: 50%; box-shadow: 0 0 0 1px #d6d8dc; }
.profile-copy { display: flex; min-width: 0; flex-direction: column; }
.profile-name { overflow: hidden; color: #25272b; font-size: 17px; line-height: 25px; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; }
.profile-tier { margin-top: 3px; color: #8a8e94; font-size: 12px; }
.account-nav { padding: 10px 0; }
.account-nav-item { box-sizing: border-box; display: flex; align-items: center; gap: 11px; width: 100%; height: 44px; margin: 0; padding: 0 20px; color: #575b61; background: #fff; border: 0; border-left: 3px solid transparent; border-radius: 0; font-size: 14px; line-height: 44px; text-align: left; }
.account-nav-item::after, .section-link::after, .asset-item::after, .order-status::after, .service-item::after, .outline-button::after, .sidebar-help button::after, .agent-service-band button::after { border: 0; }
.account-nav-item .yticon { width: 18px; color: #7a7e84; font-size: 18px; }
.account-nav-item.active { color: #c81623; background: #fff5f5; border-left-color: #c81623; font-weight: 600; }
.account-nav-item.active .yticon { color: #c81623; }
.sidebar-help { margin: 10px 16px 18px; padding: 15px; color: #6e7379; background: #f7f8f9; border-radius: 4px; font-size: 12px; }
.sidebar-help text { display: block; }
.sidebar-help button { margin: 8px 0 0; padding: 0; color: #c81623; background: transparent; border: 0; font-size: 13px; line-height: 22px; text-align: left; }
.member-content { min-width: 0; }
.welcome-row { display: flex; align-items: flex-end; justify-content: space-between; min-height: 62px; margin-bottom: 18px; }
.page-eyebrow { display: block; color: #c81623; font-size: 11px; font-weight: 700; }
.page-title { display: block; margin-top: 6px; color: #202226; font-size: 25px; line-height: 34px; font-weight: 700; }
.outline-button { height: 36px; margin: 0; padding: 0 17px; color: #555a60; background: #fff; border: 1px solid #d3d5d8; border-radius: 3px; font-size: 13px; line-height: 34px; }
.panel { background: #fff; border: 1px solid #e2e3e5; border-radius: 6px; }
.section-heading { display: flex; align-items: center; justify-content: space-between; min-height: 68px; padding: 0 22px; border-bottom: 1px solid #ededed; }
.section-heading > view { display: flex; align-items: baseline; gap: 10px; }
.section-title { color: #25272b; font-size: 17px; font-weight: 700; }
.section-note { color: #92969c; font-size: 12px; }
.section-link { margin: 0; padding: 5px 0; color: #70747a; background: transparent; border: 0; font-size: 12px; }
.asset-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); padding: 22px 0; }
.asset-item { display: flex; flex-direction: column; align-items: center; justify-content: center; min-width: 0; height: 74px; margin: 0; padding: 0; color: inherit; background: #fff; border: 0; border-right: 1px solid #ececec; border-radius: 0; line-height: normal; }
.asset-item:last-child { border-right: 0; }
.asset-value { color: #24262a; font-size: 23px; line-height: 30px; font-weight: 700; }
.asset-value.account-status { color: #16794a; font-size: 17px; }
.asset-label { margin-top: 7px; color: #7e8288; font-size: 12px; }
.order-dashboard { margin-top: 18px; }
.order-status-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); padding: 22px 12px 24px; }
.order-status { display: flex; flex-direction: column; align-items: center; min-width: 0; min-height: 126px; margin: 0; padding: 12px 10px; color: inherit; background: #fff; border: 0; border-right: 1px solid #ececec; border-radius: 0; line-height: normal; }
.order-status:last-child { border-right: 0; }
.order-icon { position: relative; width: 40px; height: 40px; color: #c81623; font-size: 30px; line-height: 40px; }
.order-badge { position: absolute; top: -6px; right: -10px; display: grid; place-items: center; min-width: 18px; height: 18px; padding: 0 4px; color: #fff; background: #c81623; border-radius: 10px; font-size: 10px; line-height: 18px; }
.order-label { margin-top: 9px; color: #34373b; font-size: 14px; font-weight: 600; }
.order-description { margin-top: 5px; overflow: hidden; max-width: 150px; color: #999da2; font-size: 11px; line-height: 18px; text-overflow: ellipsis; white-space: nowrap; }
.services-section { margin-top: 22px; }
.section-heading.standalone { min-height: 54px; padding: 0; border: 0; }
.service-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.service-item { box-sizing: border-box; display: grid; grid-template-columns: 38px minmax(0, 1fr) 14px; gap: 11px; align-items: center; min-width: 0; min-height: 86px; margin: 0; padding: 16px; color: inherit; background: #fff; border: 1px solid #e2e3e5; border-radius: 5px; line-height: normal; text-align: left; }
.service-icon { display: grid; place-items: center; width: 38px; height: 38px; color: #c81623; background: #fff1f1; border-radius: 4px; font-size: 21px; }
.service-copy { display: flex; min-width: 0; flex-direction: column; }
.service-title { color: #303338; font-size: 14px; font-weight: 600; }
.service-note { overflow: hidden; margin-top: 5px; color: #969a9f; font-size: 11px; line-height: 17px; text-overflow: ellipsis; white-space: nowrap; }
.service-arrow { color: #b0b3b7; font-size: 22px; }
.agent-service-band { display: grid; grid-template-columns: 48px minmax(0, 1fr) auto; gap: 16px; align-items: center; margin-top: 18px; padding: 20px 22px; color: #f6f7f8; background: #282b30; border-left: 4px solid #c81623; }
.agent-symbol { display: grid; place-items: center; width: 44px; height: 44px; color: #fff; background: #c81623; border-radius: 4px; font-size: 14px; font-weight: 800; }
.agent-copy { display: flex; flex-direction: column; }
.agent-copy text:first-child { font-size: 16px; font-weight: 700; }
.agent-copy text:last-child { margin-top: 5px; color: #b9bdc2; font-size: 12px; line-height: 19px; }
.agent-service-band button { height: 36px; margin: 0; padding: 0 17px; color: #25272b; background: #fff; border: 0; border-radius: 3px; font-size: 13px; line-height: 36px; }

@media screen and (max-width: 767px) {
  .member-workspace { display: block; width: calc(100% - 24px); padding: 14px 0 88px; }
  .member-sidebar { margin-bottom: 12px; }
  .profile-block { padding: 18px; }
  .portrait { width: 52px; height: 52px; }
  .account-nav, .sidebar-help { display: none; }
  .welcome-row { min-height: 48px; margin: 0 2px 12px; }
  .page-eyebrow { display: none; }
  .page-title { font-size: 20px; }
  .outline-button { height: 32px; padding: 0 12px; line-height: 30px; }
  .section-heading { min-height: 58px; padding: 0 15px; }
  .section-heading > view { display: block; }
  .section-note { display: block; margin-top: 3px; }
  .asset-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); padding: 8px 0; }
  .asset-item { height: 82px; }
  .asset-item:nth-child(2) { border-right: 0; }
  .asset-item:nth-child(-n+2) { border-bottom: 1px solid #ececec; }
  .order-status-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); padding: 8px; }
  .order-status { border-bottom: 1px solid #ececec; }
  .order-status:nth-child(2) { border-right: 0; }
  .order-status:nth-child(n+3) { border-bottom: 0; }
  .service-grid { grid-template-columns: 1fr; gap: 8px; }
  .agent-service-band { grid-template-columns: 42px minmax(0, 1fr); padding: 18px 15px; }
  .agent-service-band button { grid-column: 1 / -1; width: 100%; }
}
</style>
