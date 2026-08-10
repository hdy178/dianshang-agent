<template>
  <view class="content">
    <scroll-view scroll-y class="left-aside">
      <view
        v-for="item in topCateList"
        :key="item.id"
        class="f-item b-b"
        :class="{ active: item.id === currentCateId }"
        @click="handleTabTap(item)"
      >
        {{ item.name }}
      </view>
    </scroll-view>
    <scroll-view scroll-with-animation scroll-y class="right-aside">
      <view class="s-list">
        <view
          @click="handleNavToList(item.id)"
          class="s-item"
          v-for="item in subCateList"
          :key="item.id"
        >
          <image
            :src="
              item.icon ||
              'http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/images/20190519/default.png'
            "
          ></image>
          <text>{{ item.name }}</text>
        </view>
      </view>
    </scroll-view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getProductCateListAPI } from '@/apis/home'
import type { PmsProductCategory } from '@/types/product'

// ===== 页面数据 =====
// 当前分类id
const currentCateId = ref(0)
// 一级分类列表
const topCateList = ref<PmsProductCategory[]>([])
// 二级分类列表
const subCateList = ref<PmsProductCategory[]>([])

const localCategory = (id: number, parentId: number, name: string, icon: string, sort: number): PmsProductCategory => ({
  id, parentId, name, level: parentId === 0 ? 0 : 1, sort, icon, productCount: 20,
  productUnit: '件', navStatus: 1, showStatus: 1, description: name, keywords: name, createTime: '',
})

const localTopCategories = [
  localCategory(1, 0, '手机数码', '/static/temp/c1.png', 1),
  localCategory(2, 0, '电脑办公', '/static/temp/c2.png', 2),
  localCategory(3, 0, '家用电器', '/static/temp/c3.png', 3),
  localCategory(4, 0, '家具家居', '/static/temp/c4.png', 4),
  localCategory(5, 0, '食品生鲜', '/static/temp/c5.png', 5),
  localCategory(6, 0, '服饰运动', '/static/temp/c6.png', 6),
]

const localSubCategories: Record<number, PmsProductCategory[]> = {
  1: ['智能手机', '耳机音响', '智能穿戴', '摄影摄像', '充电配件'].map((name, index) => localCategory(11 + index, 1, name, `/static/temp/cate${5 + index}.jpg`, index)),
  2: ['轻薄本', '游戏本', '台式电脑', '显示器', '键鼠外设'].map((name, index) => localCategory(21 + index, 2, name, `/static/temp/cate${1 + index}.jpg`, index)),
  3: ['生活电器', '厨房电器', '个护健康', '电视影音', '清洁电器'].map((name, index) => localCategory(31 + index, 3, name, `/static/temp/cate${13 + index}.jpg`, index)),
  4: ['办公家具', '卧室家具', '家纺用品', '灯具照明', '收纳用品'].map((name, index) => localCategory(41 + index, 4, name, `/static/temp/cate${12 + index}.jpg`, index)),
  5: ['休闲零食', '粮油调味', '饮料冲调', '生鲜果蔬', '营养保健'].map((name, index) => localCategory(51 + index, 5, name, `/static/temp/cate${17 + index}.jpg`, index)),
  6: ['男装', '女装', '运动户外', '鞋靴', '箱包'].map((name, index) => localCategory(61 + index, 6, name, `/static/temp/cate${20 + index}.jpg`, index)),
}

// ===== 数据加载 =====
// 加载分类数据
const loadData = async () => {
  if (import.meta.env.VITE_LOCAL_CATALOG === 'true') {
    topCateList.value = localTopCategories
    currentCateId.value = localTopCategories[0].id
    subCateList.value = localSubCategories[currentCateId.value]
    return
  }
  try {
    // 获取一级分类数据
    const res = await getProductCateListAPI('0')
    topCateList.value = res.data
    if (topCateList.value.length > 0) {
      currentCateId.value = topCateList.value[0].id
      // 获取二级分类数据
      const subRes = await getProductCateListAPI(String(currentCateId.value))
      subCateList.value = subRes.data
    }
  } catch (e) {
    console.error('加载分类数据失败', e)
  }
}

// ===== 生命周期 =====
// 页面加载时执行
onLoad(() => {
  loadData()
})

// ===== 事件处理方法 =====
// 一级分类点击
const handleTabTap = async (item: PmsProductCategory) => {
  currentCateId.value = item.id
  if (import.meta.env.VITE_LOCAL_CATALOG === 'true') {
    subCateList.value = localSubCategories[item.id] || []
    return
  }
  try {
    const res = await getProductCateListAPI(String(item.id))
    subCateList.value = res.data
  } catch (e) {
    console.error('加载子分类失败', e)
  }
}

// 导航到商品列表
const handleNavToList = (sid: number) => {
  uni.navigateTo({
    url: `/pages/product/list?fid=${currentCateId.value}&sid=${sid}`,
  })
}
</script>

<style lang="scss">
page {
  height: 100%;
  background-color: #f8f8f8;
}
</style>

<style lang="scss" scoped>
.content {
  height: 100%;
  background-color: #f8f8f8;
  display: flex;
}

.left-aside {
  flex-shrink: 0;
  width: 25%;
  max-width: 120px;
  height: 100%;
  background-color: #fff;
}

.f-item {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100rpx;
  font-size: 28rpx;
  color: #606266;
  position: relative;

  &.active {
    color: #fa436a;
    background: #f8f8f8;

    &::before {
      content: '';
      position: absolute;
      left: 0;
      top: 50%;
      transform: translateY(-50%);
      height: 36rpx;
      width: 8rpx;
      background-color: #fa436a;
      border-radius: 0 4px 4px 0;
      opacity: 0.8;
    }
  }
}

.right-aside {
  flex: 1;
  overflow: hidden;
  padding-left: 20rpx;
}

.s-list {
  margin-top: 20rpx;
  display: flex;
  flex-wrap: wrap;
  width: 100%;
  background: #fff;
  padding-top: 12rpx;

  &::after {
    content: '';
    flex: 99;
    height: 0;
  }
}

.s-item {
  flex-shrink: 0;
  display: flex;
  justify-content: center;
  align-items: center;
  flex-direction: column;
  width: 33%;
  font-size: 26rpx;
  color: #666;
  padding-bottom: 20rpx;

  image {
    width: 140rpx;
    height: 140rpx;
  }
}
</style>
