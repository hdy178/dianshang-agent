<template>
  <view class="desktop-discovery-page">
    <view class="discovery-banner discovery-banner-brand">
      <image class="discovery-banner-image" :src="'/local/catalog/amazon-2023/B08HDVZR4S.jpg'" mode="aspectFill" />
      <view class="discovery-banner-copy">
        <text class="discovery-kicker">BRAND PAVILION</text>
        <text class="discovery-title">品牌馆</text>
        <text class="discovery-subtitle">汇集品质品牌与官方商品，一站探索品牌专区</text>
      </view>
    </view>

    <view class="discovery-heading">
      <view>
        <text class="discovery-heading-label">商城 / 品牌馆</text>
        <text class="discovery-heading-title">推荐品牌</text>
      </view>
      <text class="discovery-count">共 {{ brandList.length }} 个品牌</text>
    </view>

    <view class="discovery-brand-grid">
      <view
        v-for="item in brandList"
        :key="item.id"
        class="discovery-brand-card"
        @click="handleNavToDetail(item)"
      >
        <view class="discovery-brand-logo">
          <image :src="item.bigPic || item.logo" mode="aspectFit" @error="handleBrandImageError(item)" />
        </view>
        <view class="discovery-brand-copy">
          <view class="discovery-brand-title-row">
            <text class="discovery-brand-title">{{ item.name }}</text>
            <text class="discovery-brand-letter">{{ item.firstLetter || 'M' }}</text>
          </view>
          <text class="discovery-brand-description">{{ item.brandDesc || item.brandStory || '品牌官方精选商品' }}</text>
          <view class="discovery-brand-meta">
            <text>{{ item.productCount || 0 }} 件商品</text>
            <text class="discovery-brand-link">进入品牌馆 ›</text>
          </view>
        </view>
      </view>
    </view>

    <view class="discovery-loading">
      <button v-if="loadingType === 'more'" class="discovery-load-button" @click="loadData">加载更多</button>
      <text v-else-if="loadingType === 'loading'">正在加载...</text>
      <text v-else>已展示全部推荐品牌</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import { getBrandRecommendListAPI } from '@/apis/brand'
import { BRAND_IMAGE_FALLBACK } from '@/utils/image-fallback'
import type { PmsBrand } from '@/types/brand'
import type { PageParam } from '@/types/common'

const loadingType = ref<'more' | 'loading' | 'nomore'>('more')
const brandList = ref<PmsBrand[]>([])
const searchParam = ref<PageParam>({ pageNum: 1, pageSize: 12 })

const loadData = async (type: 'refresh' | 'add' = 'add') => {
  if (loadingType.value === 'loading' || (type === 'add' && loadingType.value === 'nomore')) return
  if (type === 'refresh') {
    searchParam.value.pageNum = 1
    brandList.value = []
  }
  loadingType.value = 'loading'
  try {
    const response = await getBrandRecommendListAPI(searchParam.value)
    const items = response.data
    brandList.value = type === 'refresh' ? items : brandList.value.concat(items)
    if (items.length < searchParam.value.pageSize) loadingType.value = 'nomore'
    else {
      searchParam.value.pageNum++
      loadingType.value = 'more'
    }
  } catch (error) {
    console.error('加载品牌馆失败', error)
    loadingType.value = brandList.value.length ? 'more' : 'nomore'
  } finally {
    if (type === 'refresh') uni.stopPullDownRefresh()
  }
}

const handleNavToDetail = (item: PmsBrand) => uni.navigateTo({ url: `/pages/brand/brandDetail?id=${item.id}` })
const handleBrandImageError = (item: PmsBrand) => {
  item.bigPic = BRAND_IMAGE_FALLBACK
  item.logo = BRAND_IMAGE_FALLBACK
}

onLoad(() => loadData())
onPullDownRefresh(() => loadData('refresh'))
onReachBottom(() => loadData())
</script>

<style lang="scss" scoped>
.desktop-discovery-page { min-height: 100vh; padding-bottom: 48px; background: #f5f5f5; }
.discovery-banner { position: relative; height: 168px; overflow: hidden; background: #202731; }
.discovery-banner-image { width: 100%; height: 100%; }
.discovery-banner::after { position: absolute; inset: 0; content: ''; background: linear-gradient(90deg, rgba(20, 24, 29, .8), rgba(20, 24, 29, .08) 68%); }
.discovery-banner-copy { position: absolute; z-index: 1; top: 50%; left: 24px; display: grid; gap: 7px; color: #fff; transform: translateY(-50%); }
.discovery-kicker { color: #ffd56b; font-size: 11px; font-weight: 700; letter-spacing: 1.5px; }
.discovery-title { font-size: 28px; font-weight: 800; }
.discovery-subtitle { font-size: 13px; }
.discovery-heading { display: flex; align-items: end; justify-content: space-between; padding: 22px 16px 13px; }
.discovery-heading > view { display: grid; gap: 5px; }
.discovery-heading-label, .discovery-count { color: #888; font-size: 12px; }
.discovery-heading-title { color: #222; font-size: 21px; font-weight: 800; }
.discovery-brand-grid { display: grid; grid-template-columns: 1fr; gap: 1px; padding: 1px; background: #e5e5e5; }
.discovery-brand-card { display: grid; grid-template-columns: 96px minmax(0, 1fr); gap: 16px; min-width: 0; padding: 18px; background: #fff; cursor: pointer; }
.discovery-brand-logo { display: grid; width: 96px; height: 96px; place-items: center; background: #f8f8f8; }
.discovery-brand-logo image { width: 78px; height: 78px; }
.discovery-brand-copy { display: grid; align-content: center; min-width: 0; }
.discovery-brand-title-row, .discovery-brand-meta { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.discovery-brand-title { overflow: hidden; color: #222; font-size: 17px; font-weight: 800; text-overflow: ellipsis; white-space: nowrap; }
.discovery-brand-letter { display: grid; flex: 0 0 26px; width: 26px; height: 26px; place-items: center; color: #e1251b; border: 1px solid #f0b8b4; font-size: 11px; font-weight: 700; }
.discovery-brand-description { display: -webkit-box; overflow: hidden; height: 36px; margin-top: 7px; color: #888; font-size: 11px; line-height: 18px; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.discovery-brand-meta { margin-top: 10px; color: #999; font-size: 11px; }
.discovery-brand-link { color: #e1251b; }
.discovery-loading { display: flex; justify-content: center; padding: 24px; color: #888; font-size: 13px; }
.discovery-load-button { width: 140px; height: 38px; border: 1px solid #ddd; border-radius: 2px; color: #444; background: #fff; font-size: 13px; line-height: 36px; }

@media screen and (min-width: 768px) {
  .desktop-discovery-page { width: min(1200px, calc(100% - 48px)); margin: 22px auto 70px; padding-bottom: 0; }
  .discovery-banner { height: 220px; }
  .discovery-banner-copy { left: 54px; gap: 9px; }
  .discovery-title { font-size: 38px; }
  .discovery-subtitle { font-size: 15px; }
  .discovery-heading { padding: 26px 4px 15px; }
  .discovery-brand-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); border: 1px solid #e5e5e5; }
  .discovery-brand-card { grid-template-columns: 116px minmax(0, 1fr); gap: 20px; min-height: 154px; padding: 18px 20px; transition: box-shadow 160ms ease; }
  .discovery-brand-card:hover { position: relative; z-index: 1; box-shadow: 0 0 0 1px #e1251b inset; }
  .discovery-brand-logo { width: 116px; height: 116px; }
  .discovery-brand-logo image { width: 94px; height: 94px; }
}

@media screen and (min-width: 1280px) {
  .discovery-brand-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .discovery-brand-card { grid-template-columns: 100px minmax(0, 1fr); gap: 15px; }
  .discovery-brand-logo { width: 100px; height: 100px; }
  .discovery-brand-logo image { width: 82px; height: 82px; }
}
</style>
