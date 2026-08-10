<template>
  <view class="desktop-discovery-page">
    <view class="discovery-banner discovery-banner-hot">
      <image class="discovery-banner-image" :src="'/local/catalog/amazon-2023/B08K2T4JFQ.jpg'" mode="aspectFill" />
      <view class="discovery-banner-copy">
        <text class="discovery-kicker">BEST SELLERS</text>
        <text class="discovery-title">热销推荐</text>
        <text class="discovery-subtitle">根据实时销量与口碑，为你筛选热门好物</text>
      </view>
    </view>

    <view class="discovery-heading">
      <view>
        <text class="discovery-heading-label">商城 / 热销推荐</text>
        <text class="discovery-heading-title">人气榜单</text>
      </view>
      <text class="discovery-count">共 {{ productList.length }} 件</text>
    </view>

    <view class="discovery-product-grid">
      <view
        v-for="(item, index) in productList"
        :key="item.id"
        class="discovery-product-card"
        @click="handleNavToDetail(item)"
      >
        <view class="discovery-image-wrap">
          <image :src="item.pic" mode="aspectFit" @error="handleProductImageError(item)" />
          <text class="discovery-rank">{{ index + 1 }}</text>
        </view>
        <text class="discovery-card-title">{{ item.name }}</text>
        <text class="discovery-card-subtitle">{{ item.subTitle || '热销口碑商品' }}</text>
        <view class="discovery-card-meta">
          <text class="discovery-price">¥{{ formatPrice(item.price) }}</text>
          <text>已售 {{ item.sale || 0 }}</text>
        </view>
      </view>
    </view>

    <view class="discovery-loading">
      <button v-if="loadingType === 'more'" class="discovery-load-button" @click="loadData">加载更多</button>
      <text v-else-if="loadingType === 'loading'">正在加载...</text>
      <text v-else>已展示全部热销商品</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import { getHotProductListAPI } from '@/apis/home'
import { PRODUCT_IMAGE_FALLBACK } from '@/utils/image-fallback'
import type { PageParam } from '@/types/common'
import type { PmsProduct } from '@/types/product'

const loadingType = ref<'more' | 'loading' | 'nomore'>('more')
const productList = ref<PmsProduct[]>([])
const searchParam = ref<PageParam>({ pageNum: 1, pageSize: 12 })

const loadData = async (type: 'refresh' | 'add' = 'add') => {
  if (loadingType.value === 'loading' || (type === 'add' && loadingType.value === 'nomore')) return
  if (type === 'refresh') {
    searchParam.value.pageNum = 1
    productList.value = []
  }
  loadingType.value = 'loading'
  try {
    const response = await getHotProductListAPI(searchParam.value)
    const items = response.data
    productList.value = type === 'refresh' ? items : productList.value.concat(items)
    if (items.length < searchParam.value.pageSize) loadingType.value = 'nomore'
    else {
      searchParam.value.pageNum++
      loadingType.value = 'more'
    }
  } catch (error) {
    console.error('加载热销商品失败', error)
    loadingType.value = productList.value.length ? 'more' : 'nomore'
  } finally {
    if (type === 'refresh') uni.stopPullDownRefresh()
  }
}

const formatPrice = (price: number) => Number(price || 0).toFixed(0)
const handleNavToDetail = (item: PmsProduct) => uni.navigateTo({ url: `/pages/product/product?id=${item.id}` })
const handleProductImageError = (item: PmsProduct) => {
  item.pic = PRODUCT_IMAGE_FALLBACK
}

onLoad(() => loadData())
onPullDownRefresh(() => loadData('refresh'))
onReachBottom(() => loadData())
</script>

<style lang="scss" scoped>
.desktop-discovery-page { min-height: 100vh; padding-bottom: 48px; background: #f5f5f5; }
.discovery-banner { position: relative; height: 168px; overflow: hidden; background: #24272c; }
.discovery-banner-image { width: 100%; height: 100%; }
.discovery-banner::after { position: absolute; inset: 0; content: ''; background: linear-gradient(90deg, rgba(18, 19, 22, .78), rgba(18, 19, 22, .08) 68%); }
.discovery-banner-copy { position: absolute; z-index: 1; top: 50%; left: 24px; display: grid; gap: 7px; color: #fff; transform: translateY(-50%); }
.discovery-kicker { color: #ffcf4a; font-size: 11px; font-weight: 700; letter-spacing: 1.5px; }
.discovery-title { font-size: 28px; font-weight: 800; }
.discovery-subtitle { font-size: 13px; }
.discovery-heading { display: flex; align-items: end; justify-content: space-between; padding: 22px 16px 13px; }
.discovery-heading > view { display: grid; gap: 5px; }
.discovery-heading-label, .discovery-count { color: #888; font-size: 12px; }
.discovery-heading-title { color: #222; font-size: 21px; font-weight: 800; }
.discovery-product-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 1px; padding: 1px; background: #e5e5e5; }
.discovery-product-card { min-width: 0; padding: 13px; background: #fff; cursor: pointer; }
.discovery-image-wrap { position: relative; aspect-ratio: 1 / 1; overflow: hidden; background: #f8f8f8; }
.discovery-image-wrap image { width: 100%; height: 100%; }
.discovery-rank { position: absolute; top: 8px; left: 8px; display: grid; width: 25px; height: 25px; place-items: center; color: #fff; background: #e1251b; font-size: 12px; font-weight: 800; }
.discovery-card-title, .discovery-card-subtitle { display: block; overflow: hidden; }
.discovery-card-title { margin-top: 11px; color: #222; font-size: 14px; font-weight: 600; line-height: 21px; text-overflow: ellipsis; white-space: nowrap; }
.discovery-card-subtitle { height: 36px; margin-top: 3px; color: #888; font-size: 11px; line-height: 18px; }
.discovery-card-meta { display: flex; align-items: center; justify-content: space-between; margin-top: 8px; color: #999; font-size: 10px; }
.discovery-price { color: #e1251b; font-size: 18px; font-weight: 800; }
.discovery-loading { display: flex; justify-content: center; padding: 24px; color: #888; font-size: 13px; }
.discovery-load-button { width: 140px; height: 38px; border: 1px solid #ddd; border-radius: 2px; color: #444; background: #fff; font-size: 13px; line-height: 36px; }

@media screen and (min-width: 768px) {
  .desktop-discovery-page { width: min(1200px, calc(100% - 48px)); margin: 22px auto 70px; padding-bottom: 0; }
  .discovery-banner { height: 220px; }
  .discovery-banner-copy { left: 54px; gap: 9px; }
  .discovery-title { font-size: 38px; }
  .discovery-subtitle { font-size: 15px; }
  .discovery-heading { padding: 26px 4px 15px; }
  .discovery-product-grid { grid-template-columns: repeat(4, minmax(0, 1fr)); border: 1px solid #e5e5e5; }
  .discovery-product-card { padding: 17px; transition: box-shadow 160ms ease; }
  .discovery-product-card:hover { position: relative; z-index: 1; box-shadow: 0 0 0 1px #e1251b inset; }
}

@media screen and (min-width: 1280px) {
  .discovery-product-grid { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}
</style>
