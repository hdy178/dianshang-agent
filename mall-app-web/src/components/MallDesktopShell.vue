<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getCartListAPI } from '@/apis/cart'
import { CART_COUNT_EVENT, getCartQuantity } from '@/utils/cart-count'

const hash = ref(typeof window === 'undefined' ? '' : window.location.hash)
const keyword = ref('')
const cartCount = ref(0)

const hiddenRoutes = new Set([
  '/pages/index/index',
  '/pages/public/login',
  '/pages/public/register',
  '/pages/agent/agent',
])

const route = computed(() => {
  const value = hash.value.replace(/^#/, '').split('?')[0]
  return !value || value === '/' ? '/pages/index/index' : value
})
const visible = computed(() => !hiddenRoutes.has(route.value))

const updateRoute = () => {
  hash.value = window.location.hash
}

const routeInterceptor = {
  complete() {
    setTimeout(updateRoute)
  },
}

const navigationMethods = ['navigateTo', 'redirectTo', 'reLaunch', 'switchTab', 'navigateBack'] as const

const navigate = (url: string, tab = false) => {
  if (tab) uni.switchTab({ url })
  else uni.navigateTo({ url })
}

const search = () => {
  const value = keyword.value.trim()
  navigate(`/pages/product/list${value ? `?keyword=${encodeURIComponent(value)}` : ''}`)
}

const openAgent = () => window.dispatchEvent(new CustomEvent('mall:agent-open'))

const updateCartCount = (event: Event) => {
  cartCount.value = Math.max(0, Number((event as CustomEvent<number>).detail) || 0)
}

const loadCartCount = async () => {
  if (!uni.getStorageSync('token')) {
    cartCount.value = 0
    return
  }
  try {
    const response = await getCartListAPI()
    cartCount.value = getCartQuantity(response.data)
  } catch {
    cartCount.value = 0
  }
}

watch(visible, (active) => {
  document.documentElement.classList.toggle('mall-desktop-shell-active', active)
}, { immediate: true })

onMounted(() => {
  window.addEventListener('hashchange', updateRoute)
  window.addEventListener('popstate', updateRoute)
  navigationMethods.forEach(method => uni.addInterceptor(method, routeInterceptor))
  window.addEventListener(CART_COUNT_EVENT, updateCartCount)
  loadCartCount()
})
onBeforeUnmount(() => {
  window.removeEventListener('hashchange', updateRoute)
  window.removeEventListener('popstate', updateRoute)
  navigationMethods.forEach(method => uni.removeInterceptor(method))
  window.removeEventListener(CART_COUNT_EVENT, updateCartCount)
  document.documentElement.classList.remove('mall-desktop-shell-active')
})
</script>

<template>
  <header v-show="visible" class="desktop-shell">
    <div class="shell-utility">
      <div class="shell-container utility-content">
        <span>您好，欢迎来到 Mall 商城</span>
        <nav aria-label="快捷服务">
          <button class="utility-link" @click="navigate('/pages/public/login')">登录 / 注册</button>
          <button class="utility-link" @click="navigate('/pages/order/order')">我的订单</button>
          <button class="utility-link" @click="navigate('/pages/user/user', true)">会员中心</button>
          <button class="utility-link" @click="navigate('/pages/merchant/index')">商家中心</button>
          <button class="utility-link" @click="openAgent">AI 智能导购</button>
        </nav>
      </div>
    </div>
    <div class="shell-container shell-main">
      <button class="shell-brand" aria-label="返回商城首页" @click="navigate('/pages/index/index', true)">
        <span class="shell-brand-mark">M</span>
        <span><strong>Mall</strong><small>品质生活商城</small></span>
      </button>
      <div class="shell-search" role="search">
        <span aria-hidden="true">⌕</span>
        <input
          v-model="keyword"
          class="shell-search-field"
          placeholder="搜索商品、品牌或型号"
          aria-label="搜索商品"
          @confirm="search"
          @keyup.enter="search"
        />
        <button class="shell-search-submit" @click="search">搜索</button>
      </div>
      <button class="shell-agent" @click="openAgent"><span>AI</span> 智能导购</button>
      <button class="shell-cart" @click="navigate('/pages/cart/cart', true)">
        购物车
        <span data-testid="desktop-cart-count" class="shell-cart-count">{{ cartCount }}</span>
      </button>
    </div>
    <div class="shell-nav">
      <nav class="shell-container" aria-label="商城主导航">
        <button class="nav-link all-categories" @click="navigate('/pages/category/category', true)">全部商品分类</button>
        <button class="nav-link" @click="navigate('/pages/index/index', true)">首页</button>
        <button class="nav-link" @click="navigate('/pages/product/newProductList')">新品首发</button>
        <button class="nav-link" @click="navigate('/pages/product/hotProductList')">热销推荐</button>
        <button class="nav-link" @click="navigate('/pages/brand/list')">品牌馆</button>
        <button class="nav-link" @click="openAgent">智能导购</button>
      </nav>
    </div>
  </header>
</template>

<style scoped>
.desktop-shell { position: fixed; inset: 0 0 auto; z-index: 700; display: none; color: #333; background: #fff; }
.shell-container { width: min(1200px, calc(100% - 48px)); margin: 0 auto; }
.shell-utility { height: 30px; color: #777; background: #f4f4f4; font-size: 12px; }
.utility-content { display: flex; align-items: center; justify-content: space-between; height: 100%; }
.utility-content nav { display: flex; height: 100%; }
.desktop-shell :deep(uni-button) { box-sizing: border-box; margin: 0; border: 0; border-radius: 0; color: inherit; background: transparent; font: inherit; line-height: normal; cursor: pointer; }
.desktop-shell :deep(uni-button::after) { border: 0; border-radius: 0; }
.utility-link { height: 30px; padding: 0 12px !important; color: #666 !important; }
.utility-link:hover { color: #e1251b !important; }
.shell-main { display: grid; grid-template-columns: 190px minmax(360px, 1fr) auto auto; gap: 18px; align-items: center; height: 76px; }
.shell-brand { display: flex; align-items: center; gap: 10px; padding: 0; text-align: left; }
.shell-brand-mark { display: grid; place-items: center; width: 44px; height: 44px; border-radius: 3px; color: #fff; background: #c81623; font-size: 26px; font-weight: 800; }
.shell-brand strong, .shell-brand small { display: block; }
.shell-brand strong { color: #c81623; font-size: 25px; line-height: 1; }
.shell-brand small { margin-top: 5px; color: #888; font-size: 10px; }
.shell-search { display: grid; grid-template-columns: 34px minmax(0, 1fr) 72px; align-items: center; height: 40px; border: 2px solid #e1251b; }
.shell-search > span { color: #e1251b; text-align: center; font-size: 21px; }
.shell-search-field { display: block; min-width: 0; width: 100%; height: 36px; color: #333; background: #fff; font-size: 13px; }
.shell-search-field :deep(.uni-input-wrapper), .shell-search-field :deep(.uni-input-input) { height: 100%; }
.shell-search-submit { align-self: stretch; height: 36px; color: #fff !important; background: #e1251b !important; font-weight: 700 !important; }
.shell-agent, .shell-cart { height: 40px; padding: 0 14px !important; border: 1px solid #ddd !important; white-space: nowrap; }
.shell-agent { color: #c81623 !important; }
.shell-cart { position: relative; min-width: 82px; }
.shell-cart-count { position: absolute; top: -8px; right: -8px; display: grid; place-items: center; min-width: 19px; height: 19px; padding: 0 5px; border-radius: 10px; color: #fff; background: #e1251b; font-size: 10px; font-weight: 700; }
.shell-agent span { display: inline-grid; place-items: center; width: 24px; height: 24px; margin-right: 5px; border-radius: 2px; color: #fff; background: #e1251b; font-size: 9px; font-weight: 800; }
.shell-nav { height: 40px; color: #fff; background: #25272a; }
.shell-nav nav { display: flex; height: 100%; }
.nav-link { min-width: 112px; height: 40px; padding: 0 20px !important; color: #fff !important; }
.nav-link:hover { background: #33363a !important; }
.shell-nav .all-categories { width: 190px; margin-right: 12px; background: #c81623; font-weight: 700; }
@media screen and (min-width: 768px) { .desktop-shell { display: block; } }
</style>
