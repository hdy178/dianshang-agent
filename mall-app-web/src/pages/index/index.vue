<template>
  <view class="mall-page">
    <view class="utility-bar">
      <view class="mall-container utility-inner">
        <text>您好，欢迎来到 Mall 商城</text>
        <view class="utility-links">
          <text @click="handleUser">登录 / 注册</text>
          <text @click="handleOrders">我的订单</text>
          <text @click="handleUser">会员中心</text>
          <text>客户服务</text>
        </view>
      </view>
    </view>

    <view class="mall-container main-header">
      <view class="brand-lockup" @click="goHome">
        <view class="brand-mark">M</view>
        <view>
          <text class="brand-name">Mall</text>
          <text class="brand-caption">品质生活商城</text>
        </view>
      </view>
      <view class="search-wrap">
        <view class="search-box" @click="handleSearch">
          <text class="search-icon">⌕</text>
          <text class="search-placeholder">搜索商品、品牌或智能导购</text>
        </view>
        <text class="search-hot">热门：手机　笔记本　办公椅　智能导购</text>
      </view>
      <view class="header-actions">
        <view class="action-link" @click="handleAgent">
          <text class="action-icon">✦</text>
          <text>AI 导购</text>
        </view>
        <view class="cart-link" @click="handleCart">
          <text class="action-icon">▢</text>
          <text>购物车</text>
          <text class="cart-count">{{ cartCount }}</text>
        </view>
      </view>
    </view>

    <view class="nav-band">
      <view class="mall-container nav-inner">
        <view class="category-trigger">全部商品分类 <text>⌄</text></view>
        <text class="nav-current" @click="goHome">首页</text>
        <text @click="handleProductList('')">精选好物</text>
        <text @click="handleProductList('手机')">手机数码</text>
        <text @click="handleProductList('电脑')">电脑办公</text>
        <text @click="handleProductList('办公椅')">家居办公</text>
        <text @click="handleAgent">智能导购</text>
      </view>
    </view>

    <view class="mall-container hero-layout">
      <view class="category-rail">
        <view v-for="category in categories" :key="category.title" class="category-row" @click="handleProductList(category.keyword)">
          <text class="category-title">{{ category.title }}</text>
          <text class="category-items">{{ category.items }}</text>
          <text class="category-arrow">›</text>
        </view>
      </view>
      <view class="hero-carousel">
        <swiper circular autoplay :interval="4200" class="hero-swiper" @change="handleSwiperChange">
          <swiper-item v-for="(banner, index) in advertiseList" :key="banner.id || index" @click="handleNavToAdvertisePage(banner)">
            <image :src="banner.pic" mode="aspectFill" @error="handleBannerImageError(index)" />
          </swiper-item>
        </swiper>
        <view class="hero-dots"><text v-for="(_, index) in advertiseList" :key="index" :class="{ active: swiperCurrent === index }"></text></view>
      </view>
      <view class="quick-panel">
        <view class="quick-user">
          <view class="avatar">M</view>
          <view><text class="quick-title">Mall 会员</text><text class="quick-subtitle">登录享专属优惠</text></view>
        </view>
        <view class="quick-buttons"><text @click="handleUser">登录</text><text @click="handleUser">注册</text></view>
        <view class="service-grid">
          <view @click="handleOrders"><text>▤</text><text>我的订单</text></view>
          <view @click="handleCart"><text>▢</text><text>购物车</text></view>
          <view @click="handleUser"><text>♧</text><text>优惠券</text></view>
          <view @click="handleAgent"><text>✦</text><text>AI 导购</text></view>
        </view>
        <view class="notice-line"><text class="notice-label">商城公告</text><text>新品上架，限时优惠</text></view>
      </view>
    </view>

    <view class="mall-container service-strip">
      <view><text class="service-icon">✓</text><view><text>品质保障</text><text>严选商品，放心购买</text></view></view>
      <view><text class="service-icon">↺</text><view><text>售后无忧</text><text>专业服务快速响应</text></view></view>
      <view><text class="service-icon">▣</text><view><text>极速配送</text><text>全程物流实时可查</text></view></view>
      <view class="agent-strip" @click="handleAgent"><text class="service-icon">✦</text><view><text>AI 智能导购</text><text>一句话找到适合你的商品</text></view><text class="strip-arrow">›</text></view>
    </view>

    <view class="mall-container section-block">
      <view class="section-heading"><view><text class="section-title">限时特惠</text><text class="section-note">精选爆款，限量抢购</text></view><text class="section-more" @click="handleProductList('')">查看全部 ›</text></view>
      <view class="product-grid deal-grid"><view v-for="item in dealProducts" :key="item.id" class="product-card" @click="handleNavToDetailPage(item)"><image :src="item.pic" mode="aspectFit" @error="handleProductImageError(item)" /><text class="product-name">{{ item.name }}</text><text class="product-subtitle">{{ item.subTitle }}</text><view class="price-row"><text class="price">¥{{ item.price }}</text><text class="sold">已售 {{ item.sale || 0 }}</text></view></view></view>
    </view>

    <view class="mall-container section-block">
      <view class="section-heading"><view><text class="section-title">精选好物</text><text class="section-note">为你挑选高品质生活好物</text></view><text class="section-more" @click="handleProductList('')">更多商品 ›</text></view>
      <view class="product-grid"><view v-for="item in recommendProductList" :key="item.id" class="product-card" @click="handleNavToDetailPage(item)"><image :src="item.pic" mode="aspectFit" @error="handleProductImageError(item)" /><text class="product-name">{{ item.name }}</text><text class="product-subtitle">{{ item.subTitle }}</text><view class="price-row"><text class="price">¥{{ item.price }}</text><text class="sold">已售 {{ item.sale || 0 }}</text></view></view></view>
    </view>

    <view class="mall-footer"><view class="mall-container"><text>Mall 商城</text><text>品质生活，从一次放心选择开始</text></view></view>
  </view>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { onLoad, onPullDownRefresh } from '@dcloudio/uni-app'
import { getHomeContentAPI, getRecommendProductListAPI } from '@/apis/home'
import { getCartListAPI } from '@/apis/cart'
import type { SmsHomeAdvertise } from '@/types/home'
import type { PmsProduct } from '@/types/product'
import { isLocalCatalogEnabled, localCatalogImage } from '@/utils/catalog'
import { CART_COUNT_EVENT, getCartQuantity } from '@/utils/cart-count'
import { PRODUCT_IMAGE_FALLBACK, pickBannerFallback } from '@/utils/image-fallback'

const swiperCurrent = ref(0)
const advertiseList = ref<SmsHomeAdvertise[]>([])
const recommendProductList = ref<PmsProduct[]>([])
const cartCount = ref(0)
const localCatalogRows: Array<[number, string, number, number, string, string]> = [
  [910000, '光域 Horizon Pro 14 英寸轻薄本', 6999, 120, '2.8K 高刷屏，32GB 内存，1TB 固态硬盘', localCatalogImage(910000)],
  [910001, '光域 Horizon Air 13 便携本', 4999, 160, '长续航轻量机身，16GB + 1TB', localCatalogImage(910001)],
  [910002, '光域 Horizon Studio 16 创作本', 8999, 80, '专业色域屏，独立显卡', localCatalogImage(910002)],
  [910003, '光域 Horizon Mini 迷你主机', 3599, 200, '小体积桌面主机，双屏输出', localCatalogImage(910003)],
  [910004, '光域 Horizon Tower 游戏台式机', 7999, 70, '高性能显卡，侧透散热机箱', localCatalogImage(910004)],
  [910005, '光域 Horizon Office 商用台式机', 4299, 180, '三年上门服务，预装正版系统', localCatalogImage(910005)],
  [910006, '光域 Horizon Flex 二合一电脑', 6299, 90, '触控翻转屏，手写笔套装', localCatalogImage(910006)],
  [910007, '光域 Horizon EDU 学习本', 3299, 220, '护眼屏与家长管理功能', localCatalogImage(910007)],
  [910008, '光域 View 27 4K 显示器', 1999, 260, '4K IPS，USB-C 一线连接', localCatalogImage(910008)],
  [910009, '光域 View 24 商务显示器', 899, 340, '低蓝光，升降旋转支架', localCatalogImage(910009)],
  [910010, '光域 Print M200 双面打印机', 1299, 150, '自动双面，支持网络打印', localCatalogImage(910010)],
  [910011, '光域 Meet 4K 会议摄像头', 699, 300, '4K 画质，双麦克风降噪', localCatalogImage(910011)],
]
const localCatalogProducts: PmsProduct[] = localCatalogRows.map(([id, name, price, stock, subTitle, image]) => ({ id, brandId: 900001, brandName: '光域', productCategoryId: id <= 910007 ? 900001 : 900002, productCategoryName: id <= 910007 ? '电脑整机' : '办公设备', name, pic: `/static/temp/${image}`, albumPics: `/static/temp/${image}`, publishStatus: 1, newStatus: 1, recommandStatus: 1, verifyStatus: 1, sort: 0, price, originalPrice: price, sale: 0, stock, promotionPrice: price, promotionType: 0, promotionStartTime: '', promotionEndTime: '', subTitle, description: `${subTitle}，企业目录商品`, detailTitle: name, detailMobileHtml: '', productSn: `ENT-${id}`, serviceIds: '1,2,3', createTime: '', updateTime: '' }))
const categories = [{ title: '手机 / 数码', keyword: '手机', items: '手机　摄影　耳机' }, { title: '电脑 / 办公', keyword: '电脑', items: '笔记本　平板　显示器' }, { title: '家用电器', keyword: '', items: '厨房电器　生活电器' }, { title: '家具 / 家居', keyword: '办公椅', items: '办公椅　桌柜　家纺' }, { title: '食品 / 生鲜', keyword: '', items: '休闲食品　粮油　饮品' }, { title: '服饰 / 鞋包', keyword: '', items: '男装　女装　运动' }]
const dealProducts = computed(() => recommendProductList.value.slice(0, 6))

const setLocalData = () => { advertiseList.value = [1, 2, 3].map((id) => ({ id, name: 'Mall 精选商品', pic: `/static/temp/banner${id}.jpg`, startTime: '', endTime: '', status: 1, clickCount: 0, orderCount: 0, url: '', note: '', sort: id, createTime: '' })); recommendProductList.value = localCatalogProducts }
const loadData = async () => {
  if (isLocalCatalogEnabled()) {
    try {
      const [homeResponse, catalogResponse] = await Promise.all([
        getHomeContentAPI(),
        getRecommendProductListAPI({ pageNum: 1, pageSize: 12 }),
      ])
      advertiseList.value = homeResponse.data?.advertiseList || []
      const products = [
        ...(homeResponse.data?.newProductList || []),
        ...(homeResponse.data?.hotProductList || []),
        ...(catalogResponse.data || []),
      ]
      recommendProductList.value = [...new Map(products.map(product => [product.id, product])).values()].slice(0, 12)
      return
    } catch {
      setLocalData()
      return
    }
  }
  try {
    const [homeResponse, catalogResponse] = await Promise.all([
      getHomeContentAPI(),
      getRecommendProductListAPI({ pageNum: 1, pageSize: 12 }),
    ])
    advertiseList.value = homeResponse.data?.advertiseList || []
    const products = [
      ...(homeResponse.data?.newProductList || []),
      ...(homeResponse.data?.hotProductList || []),
      ...(catalogResponse.data || []),
    ]
    recommendProductList.value = [...new Map(products.map(product => [product.id, product])).values()].slice(0, 12)
  } catch {
    setLocalData()
  } finally {
    uni.stopPullDownRefresh()
  }
}
onLoad(loadData)
onPullDownRefresh(loadData)
const updateCartCount = (event: Event) => { cartCount.value = Math.max(0, Number((event as CustomEvent<number>).detail) || 0) }
onMounted(async () => {
  window.addEventListener(CART_COUNT_EVENT, updateCartCount)
  if (!uni.getStorageSync('token')) return
  try {
    const response = await getCartListAPI()
    cartCount.value = getCartQuantity(response.data)
  } catch {
    cartCount.value = 0
  }
})
onBeforeUnmount(() => window.removeEventListener(CART_COUNT_EVENT, updateCartCount))
const handleSwiperChange = (event: any) => { swiperCurrent.value = event.detail.current }
const handleNavToDetailPage = (item: PmsProduct) => uni.navigateTo({ url: `/pages/product/product?id=${item.id}` })
const handleNavToAdvertisePage = (_item: SmsHomeAdvertise) => undefined
const handleBannerImageError = (index: number) => {
  const banner = advertiseList.value[index]
  if (!banner) return
  banner.pic = pickBannerFallback(index)
}
const handleProductImageError = (item: PmsProduct) => {
  item.pic = PRODUCT_IMAGE_FALLBACK
  item.albumPics = PRODUCT_IMAGE_FALLBACK
}
const handleSearch = () => uni.navigateTo({ url: '/pages/product/search' })
const handleAgent = () => {
  // #ifdef H5
  window.dispatchEvent(new CustomEvent('mall:agent-open'))
  // #endif
  // #ifndef H5
  uni.navigateTo({ url: '/pages/agent/agent' })
  // #endif
}
const handleCart = () => uni.switchTab({ url: '/pages/cart/cart' })
const handleUser = () => uni.switchTab({ url: '/pages/user/user' })
const handleOrders = () => uni.navigateTo({ url: '/pages/order/order' })
const handleProductList = (keyword: string) => uni.navigateTo({ url: `/pages/product/list${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}` })
const goHome = () => uni.switchTab({ url: '/pages/index/index' })
</script>

<style lang="scss" scoped>
page { background: #f5f6f7; }
.mall-page { color: #202124; background: #f5f6f7; min-height: 100vh; }
.mall-container { width: min(1200px, calc(100% - 48px)); margin: 0 auto; }
.utility-bar { height: 32px; background: #f1f2f3; color: #65676b; font-size: 12px; }
.utility-inner, .utility-links, .main-header, .nav-inner, .quick-user, .quick-buttons, .service-strip > view, .section-heading, .price-row { display: flex; align-items: center; }
.utility-inner { height: 100%; justify-content: space-between; }.utility-links { gap: 22px; }.utility-links text, .section-more, .nav-inner > text, .category-row { cursor: pointer; }
.main-header { min-height: 98px; gap: 50px; }.brand-lockup { display: flex; align-items: center; gap: 10px; width: 180px; cursor: pointer; }.brand-mark { width: 44px; height: 44px; line-height: 44px; text-align: center; background: #d92d35; color: white; font-size: 28px; font-weight: 800; border-radius: 4px; }.brand-name { display: block; font-size: 28px; font-weight: 800; color: #d92d35; }.brand-caption { display: block; color: #92959a; font-size: 11px; margin-top: 2px; }
.search-wrap { flex: 1; max-width: 680px; }.search-box { display: flex; align-items: center; height: 42px; border: 2px solid #d92d35; background: white; cursor: text; }.search-icon { color: #d92d35; font-size: 27px; padding: 0 12px; }.search-placeholder { color: #9b9da1; font-size: 14px; }.search-hot { display: block; margin-top: 7px; color: #888b90; font-size: 11px; }
.header-actions { display: flex; gap: 22px; color: #414347; font-size: 13px; white-space: nowrap; }.action-link, .cart-link { position: relative; cursor: pointer; }.action-icon { color: #d92d35; font-size: 20px; vertical-align: middle; margin-right: 4px; }.cart-count { position: absolute; top: -13px; right: -12px; min-width: 16px; height: 16px; line-height: 16px; text-align: center; color: white; background: #d92d35; border-radius: 9px; font-size: 10px; }
.nav-band { height: 42px; background: #26282b; color: white; }.nav-inner { height: 100%; gap: 38px; font-size: 14px; }.nav-inner > text { color: #e4e5e7; }.nav-inner > text:hover, .nav-current { color: #fff !important; }.category-trigger { align-self: stretch; width: 220px; line-height: 42px; padding-left: 24px; background: #d92d35; font-weight: 700; }.category-trigger text { float: right; margin-right: 24px; font-size: 18px; }
.hero-layout { display: grid; grid-template-columns: 220px minmax(0, 1fr) 238px; gap: 12px; margin-top: 16px; }.category-rail, .quick-panel { background: white; }.category-rail { padding: 10px 0; }.category-row { position: relative; min-height: 57px; padding: 9px 30px 8px 22px; }.category-row:hover { background: #fff2f2; }.category-title { display: block; font-size: 14px; font-weight: 700; }.category-items { display: block; color: #898c90; font-size: 11px; margin-top: 5px; white-space: nowrap; }.category-arrow { position: absolute; right: 13px; top: 18px; color: #aaa; font-size: 20px; }.hero-carousel { position: relative; min-width: 0; height: 342px; overflow: hidden; background: #e9eaec; }.hero-swiper, .hero-swiper image { width: 100%; height: 100%; }.hero-dots { position: absolute; bottom: 14px; left: 0; right: 0; text-align: center; }.hero-dots text { display: inline-block; width: 18px; height: 3px; margin: 0 3px; background: rgba(255,255,255,.65); }.hero-dots text.active { background: #d92d35; }
.quick-panel { padding: 22px 18px 0; }.quick-user { gap: 10px; }.avatar { width: 44px; height: 44px; line-height: 44px; text-align: center; border-radius: 50%; background: #f7d8d9; color: #d92d35; font-size: 20px; font-weight: 800; }.quick-title, .quick-subtitle { display: block; }.quick-title { font-size: 14px; font-weight: 700; }.quick-subtitle { color: #888b90; font-size: 11px; margin-top: 4px; }.quick-buttons { gap: 10px; margin: 20px 0; }.quick-buttons text { flex: 1; height: 30px; line-height: 30px; text-align: center; border: 1px solid #d92d35; color: #d92d35; font-size: 12px; cursor: pointer; }.quick-buttons text:first-child { color: white; background: #d92d35; }.service-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px 8px; border-top: 1px solid #f0f1f2; padding: 17px 0; }.service-grid view { display: flex; flex-direction: column; align-items: center; gap: 5px; color: #72757a; font-size: 11px; cursor: pointer; }.service-grid view text:first-child { color: #d92d35; font-size: 19px; }.notice-line { border-top: 1px solid #f0f1f2; padding-top: 15px; color: #777a7f; font-size: 11px; white-space: nowrap; overflow: hidden; }.notice-label { color: #d92d35; margin-right: 8px; }
.service-strip { display: grid; grid-template-columns: repeat(4, 1fr); margin-top: 14px; background: white; border-top: 1px solid #eee; border-bottom: 1px solid #eee; }.service-strip > view { gap: 12px; min-height: 78px; padding: 0 24px; border-right: 1px solid #eee; }.service-strip > view:last-child { border-right: 0; }.service-icon { color: #d92d35; font-size: 24px; }.service-strip view view text { display: block; }.service-strip view view text:first-child { font-size: 14px; font-weight: 700; }.service-strip view view text:last-child { margin-top: 5px; color: #94969a; font-size: 11px; }.agent-strip { cursor: pointer; }.strip-arrow { margin-left: auto; font-size: 22px; color: #aaa; }
.section-block { margin-top: 24px; }.section-heading { justify-content: space-between; margin-bottom: 12px; }.section-title { font-size: 22px; font-weight: 800; }.section-note { margin-left: 12px; color: #96999d; font-size: 12px; }.section-more { color: #777a7f; font-size: 12px; }.product-grid { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 12px; }.product-card { min-width: 0; padding: 12px; background: white; cursor: pointer; transition: transform .2s, box-shadow .2s; }.product-card:hover { transform: translateY(-3px); box-shadow: 0 6px 18px rgba(31,35,41,.12); }.product-card image { display: block; width: 100%; height: 156px; background: #f7f8f9; }.product-name { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; margin-top: 12px; font-size: 14px; }.product-subtitle { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; margin-top: 7px; color: #96999d; font-size: 11px; }.price-row { justify-content: space-between; margin-top: 12px; }.price { color: #d92d35; font-size: 18px; font-weight: 800; }.sold { color: #a0a2a5; font-size: 10px; }.mall-footer { margin-top: 44px; padding: 32px 0; background: #282a2d; color: #b9bbbe; }.mall-footer text { margin-right: 28px; font-size: 12px; }
@media screen and (max-width: 767px) { .mall-container { width: calc(100% - 24px); }.utility-bar, .nav-band, .category-rail, .quick-panel, .service-strip, .brand-caption { display: none; }.main-header { min-height: 92px; gap: 10px; flex-wrap: wrap; }.brand-lockup { width: auto; }.brand-mark { width: 35px; height: 35px; line-height: 35px; font-size: 22px; }.brand-name { font-size: 22px; }.search-wrap { order: 3; flex-basis: 100%; }.search-hot { display: none; }.header-actions { margin-left: auto; gap: 8px; font-size: 11px; }.action-icon { font-size: 16px; }.hero-layout { display: block; margin-top: 0; }.hero-carousel { height: 190px; }.section-block { margin-top: 18px; }.section-title { font-size: 18px; }.section-note { display: none; }.product-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }.product-card image { height: 150px; }.deal-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }.mall-footer { margin-top: 26px; } }
</style>
