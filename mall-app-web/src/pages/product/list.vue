<template>
  <view class="content">
    <!-- 搜索栏 -->
    <view class="search-bar">
      <view class="search-input-wrap" @click="handleNavToSearch">
        <text class="yticon icon-sousuo"></text>
        <text class="search-text">{{ currentKeyword || '请输入商品 如：手机' }}</text>
      </view>
      <text class="cate-btn yticon icon-fenlei1" @click="handleToggleCateMask('show')"></text>
    </view>

    <!-- 顶部筛选导航栏 -->
    <view class="navbar">
      <!-- 综合排序 -->
      <view class="nav-item" :class="{ current: filterIndex === 0 }" @click="handleTabClick(0)">
        综合排序
      </view>
      <!-- 销量优先 -->
      <view class="nav-item" :class="{ current: filterIndex === 1 }" @click="handleTabClick(1)">
        销量优先
      </view>
      <!-- 价格排序 -->
      <view class="nav-item" :class="{ current: filterIndex === 2 }" @click="handleTabClick(2)">
        <text>价格</text>
        <view class="p-box">
          <text
            :class="{ active: priceOrder === 1 && filterIndex === 2 }"
            class="yticon icon-shang"
          ></text>
          <text
            :class="{ active: priceOrder === 2 && filterIndex === 2 }"
            class="yticon icon-shang xia"
          ></text>
        </view>
      </view>
    </view>

    <view class="desktop-breadcrumb">
      <text>Mall 商城</text><text class="crumb-arrow">›</text>
      <strong>{{ currentKeyword || '全部商品' }}</strong>
      <text class="result-count">共 {{ productList.length }} 件商品</text>
    </view>

    <view class="catalog-layout">
      <aside class="desktop-category-panel">
        <view class="category-panel-title">商品分类</view>
        <view v-for="category in cateList" :key="category.id" class="desktop-category-group">
          <strong>{{ category.name }}</strong>
          <button
            v-for="child in category.children"
            :key="child.id"
            :class="{ active: child.id === searchParam.productCategoryId }"
            @click="handleCateChange(child)"
          >
            {{ child.name }}
          </button>
        </view>
        <button v-if="searchParam.productCategoryId" class="reset-category" @click="handleClearCate">查看全部商品</button>
      </aside>

      <!-- 商品列表 -->
      <view class="goods-list">
        <view
          v-for="item in productList"
          :key="item.id"
          class="goods-item"
          @click="handleNavToDetail(item)"
        >
          <view class="image-wrapper">
            <image :src="item.pic" mode="aspectFill" @error="handleProductImageError(item)"></image>
          </view>
          <text class="title clamp">{{ item.name }}</text>
          <text class="title2">{{ item.subTitle }}</text>
          <view class="price-box">
            <text class="price">{{ item.price }}</text>
            <text>已售 {{ item.sale }}</text>
          </view>
        </view>
      </view>
    </view>

    <!-- 加载状态 -->
    <view class="loading-more">
      <text v-if="loadingType === 'loading'">加载中...</text>
      <text v-else-if="loadingType === 'nomore'">没有更多了</text>
    </view>

    <!-- 分类选择面板 -->
    <view
      class="cate-mask"
      :class="cateMaskState === 0 ? 'none' : cateMaskState === 1 ? 'show' : ''"
      @click="handleToggleCateMask"
    >
      <view
        class="cate-content"
        @click.stop.prevent="stopPrevent"
        @touchmove.stop.prevent="stopPrevent"
      >
        <view class="cate-header">
          <text class="cate-title">分类筛选</text>
          <text v-if="searchParam.productCategoryId" class="cate-clear" @click="handleClearCate">
            清空
          </text>
        </view>
        <scroll-view scroll-y class="cate-list">
          <view v-for="item in cateList" :key="item.id">
            <!-- 一级分类 -->
            <view class="cate-item b-b two">{{ item.name }}</view>
            <!-- 二级分类 -->
            <view
              v-for="tItem in item.children"
              :key="tItem.id"
              class="cate-item b-b"
              :class="{ active: tItem.id === searchParam.productCategoryId }"
              @click="handleCateChange(tItem)"
            >
              {{ tItem.name }}
            </view>
          </view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { onLoad, onPageScroll, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import { getCategoryTreeAPI, searchProductListAPI } from '@/apis/product'
import { isLocalCatalogEnabled, localCatalogImage } from '@/utils/catalog'
import { PRODUCT_IMAGE_FALLBACK } from '@/utils/image-fallback'
import type { CategoryTreeNode, ProductListParam, PmsProduct } from '@/types/product'

// ===== 常量 =====
// 导航栏位置
const headerPosition = ref<'fixed' | 'absolute'>('fixed')
// 导航栏顶部距离
const headerTop = ref('0px')
// 分类面板状态：0-隐藏，1-显示，2-过渡
const cateMaskState = ref(0)
// 筛选索引：0-综合排序，1-销量，2-价格
const filterIndex = ref(0)
// 价格排序：0-无，1-从低到高，2-从高到低
const priceOrder = ref(0)
// 加载状态：more-可加载，loading-加载中，nomore-没有更多
const loadingType = ref<'more' | 'loading' | 'nomore'>('more')

// ===== 页面数据 =====
// 当前搜索关键字
const currentKeyword = ref('')
// 分类树列表
const cateList = ref<CategoryTreeNode[]>([])
// 商品列表
const productList = ref<PmsProduct[]>([])
// 搜索参数
const searchParam = ref<ProductListParam>({
  productCategoryId: undefined,
  pageNum: 1,
  pageSize: 20,
  sort: 0,
})

// ===== loadData =====
// 加载分类树
const loadCateList = async () => {
  if (isLocalCatalogEnabled()) {
    cateList.value = [
      { id: 1, name: '手机数码', children: [{ id: 11, name: '智能手机' }, { id: 12, name: '数码配件' }] },
      { id: 2, name: '电脑办公', children: [{ id: 21, name: '轻薄本' }, { id: 22, name: '游戏本' }, { id: 23, name: '办公设备' }] },
      { id: 3, name: '家用电器', children: [{ id: 31, name: '生活电器' }, { id: 32, name: '厨房电器' }] },
      { id: 4, name: '家居生活', children: [{ id: 41, name: '家具' }, { id: 42, name: '居家日用' }] },
    ]
    return
  }
  try {
    const res = await getCategoryTreeAPI()
    cateList.value = res.data
  } catch (e) {
    console.error('加载分类树失败', e)
  }
}

// 加载商品列表
const loadData = async (type: 'refresh' | 'add' = 'add') => {
  // 没有更多直接返回
  if (type === 'add' && loadingType.value === 'nomore') {
    return
  }

  if (type === 'add') {
    loadingType.value = 'loading'
  } else {
    loadingType.value = 'more'
  }

  // 刷新时重置页码和列表
  if (type === 'refresh') {
    searchParam.value.pageNum = 1
    productList.value = []
  }

  // 设置排序参数
  if (filterIndex.value === 0) {
    searchParam.value.sort = 0
  } else if (filterIndex.value === 1) {
    searchParam.value.sort = 2
  } else if (filterIndex.value === 2) {
    searchParam.value.sort = priceOrder.value === 1 ? 3 : 4
  }

  try {
    if (isLocalCatalogEnabled()) {
      try {
        const res = await searchProductListAPI(searchParam.value)
        const list = res.data.list
        productList.value = type === 'refresh' ? list : productList.value.concat(list)
        loadingType.value = list.length < searchParam.value.pageSize ? 'nomore' : 'more'
        if (type === 'refresh') uni.stopPullDownRefresh()
        return
      } catch (error) {
        console.warn('local catalog API failed, falling back to static data', error)
      }
      const keyword = searchParam.value.keyword?.toLowerCase() || ''
      const catalog: Array<[number, string, number, number, string, string, number, number]> = [
        [910000, '光域 Horizon Pro 14 英寸轻薄本', 6999, 120, '2.8K 高刷屏，32GB 内存，1TB 固态硬盘', localCatalogImage(910000), 21, 1680],
        [910001, '光域 Horizon Air 13 便携本', 4999, 160, '长续航轻量机身，16GB + 1TB', localCatalogImage(910001), 21, 1320],
        [910002, '光域 Horizon Studio 16 创作本', 8999, 80, '专业色域屏，独立显卡', localCatalogImage(910002), 22, 890],
        [910003, '光域 Horizon Mini 迷你主机', 3599, 200, '小体积桌面主机，双屏输出', localCatalogImage(910003), 21, 760],
        [910004, '光域 Horizon Tower 游戏台式机', 7999, 70, '高性能显卡，侧透散热机箱', localCatalogImage(910004), 22, 640],
        [910005, '光域 Horizon Office 商用台式机', 4299, 180, '三年上门服务，预装正版系统', localCatalogImage(910005), 21, 580],
        [910006, '光域 Horizon Flex 二合一电脑', 6299, 90, '触控翻转屏，手写笔套装', localCatalogImage(910006), 21, 430],
        [910007, '光域 Horizon EDU 学习本', 3299, 220, '护眼屏与家长管理功能', localCatalogImage(910007), 21, 920],
        [910008, '光域 View 27 4K 显示器', 1999, 260, '4K IPS，USB-C 一线连接', localCatalogImage(910008), 23, 1100],
        [910009, '光域 View 24 商务显示器', 899, 340, '低蓝光，升降旋转支架', localCatalogImage(910009), 23, 960],
        [910010, '光域 Print M200 双面打印机', 1299, 150, '自动双面，支持网络打印', localCatalogImage(910010), 23, 520],
        [910011, '光域 Meet 4K 会议摄像头', 699, 300, '4K 画质，双麦克风降噪', localCatalogImage(910011), 23, 740],
      ]
      let localProducts: PmsProduct[] = catalog.map(([id, name, price, stock, subTitle, image, categoryId, sale]) => ({
        id, brandId: 0, brandName: 'Mall 本地精选', productCategoryId: categoryId, productCategoryName: '精选商品',
        name, pic: `/static/temp/${image}`, albumPics: `/static/temp/${image}`, publishStatus: 1,
        newStatus: 1, recommandStatus: 1, verifyStatus: 1, sort: 0, price, originalPrice: price,
        sale, stock, promotionPrice: 0, promotionType: 0, promotionStartTime: '', promotionEndTime: '',
        subTitle, description: `${subTitle}，本地目录商品`, detailTitle: name, detailMobileHtml: '',
        productSn: `LOCAL-${id}`, serviceIds: '', createTime: '', updateTime: '',
      }))
      const categoryKeywords: Record<number, string> = {
        11: '手机 智能手机', 12: '手机 数码 耳机 手表',
        21: '电脑 笔记本 轻薄本 办公', 22: '电脑 笔记本 游戏本', 23: '电脑 办公 显示器 键盘 鼠标',
        31: '家电 生活电器', 32: '家电 厨房电器', 41: '家具 办公椅', 42: '家居 日用',
      }
      localProducts = localProducts.filter((item) =>
        (!keyword || item.name.toLowerCase().includes(keyword) || item.subTitle.toLowerCase().includes(keyword)
          || (categoryKeywords[item.productCategoryId] || '').includes(keyword))
        && (!searchParam.value.productCategoryId || item.productCategoryId === searchParam.value.productCategoryId),
      )
      if (searchParam.value.sort === 2) localProducts.sort((left, right) => right.sale - left.sale)
      if (searchParam.value.sort === 3) localProducts.sort((left, right) => left.price - right.price)
      if (searchParam.value.sort === 4) localProducts.sort((left, right) => right.price - left.price)
      const filtered = localProducts
      const pageSize = searchParam.value.pageSize
      const start = (searchParam.value.pageNum - 1) * pageSize
      const list = filtered.slice(start, start + pageSize)
      productList.value = type === 'refresh' ? list : productList.value.concat(list)
      loadingType.value = list.length < pageSize ? 'nomore' : 'more'
      if (type === 'refresh') uni.stopPullDownRefresh()
      return
    }
    const res = await searchProductListAPI(searchParam.value)
    const list = res.data.list

    if (list.length === 0) {
      // 没有更多了
      loadingType.value = 'nomore'
      searchParam.value.pageNum--
    } else if (list.length < searchParam.value.pageSize) {
      loadingType.value = 'nomore'
      searchParam.value.pageNum--
    } else {
      loadingType.value = 'more'
    }

    // 追加或替换数据
    productList.value = productList.value.concat(list)

    // 刷新时停止加载动画
    if (type === 'refresh') {
      uni.hideLoading()
      uni.stopPullDownRefresh()
    }
  } catch (e) {
    console.error('加载商品列表失败', e)
    loadingType.value = 'more'
  }
}

// ===== onLoad =====
// 页面加载
onLoad((options) => {
  // #ifdef H5
  const pageHead = document.getElementsByTagName('uni-page-head')[0] as HTMLElement | undefined
  if (pageHead) {
    headerTop.value = pageHead.offsetHeight + 'px'
  }
  // #endif

  // 设置搜索关键字
  if (options?.keyword) {
    let decodedKeyword = options.keyword
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const decoded = decodeURIComponent(decodedKeyword)
        if (decoded === decodedKeyword) break
        decodedKeyword = decoded
      } catch {
        break
      }
    }
    currentKeyword.value = decodedKeyword
    searchParam.value.keyword = currentKeyword.value
  }

  // 设置分类参数
  if (options?.sid) {
    searchParam.value.productCategoryId = Number(options.sid)
  }

  // 加载分类和商品
  loadCateList()
  loadData()
})

// ===== onPageScroll =====
// 页面滚动
onPageScroll((e) => {
  // 兼容iOS端下拉时顶部漂移
  if (e.scrollTop >= 0) {
    headerPosition.value = 'fixed'
  } else {
    headerPosition.value = 'absolute'
  }
})

// ===== onPullDownRefresh =====
// 下拉刷新
onPullDownRefresh(() => {
  loadData('refresh')
})

// ===== onReachBottom =====
// 上拉加载
onReachBottom(() => {
  searchParam.value.pageNum++
  loadData()
})

// ===== 事件处理方法 =====
// 筛选标签点击
const handleTabClick = (index: number) => {
  if (filterIndex.value === index && index !== 2) {
    return
  }

  filterIndex.value = index

  // 价格排序切换
  if (index === 2) {
    priceOrder.value = priceOrder.value === 1 ? 2 : 1
  } else {
    priceOrder.value = 0
  }

  // 滚动到顶部并刷新
  uni.pageScrollTo({
    duration: 300,
    scrollTop: 0,
  })
  loadData('refresh')
  uni.showLoading({ title: '正在加载' })
}

// 切换分类面板
const handleToggleCateMask = (type?: 'show' | 'hide') => {
  const timer = type === 'show' ? 10 : 300
  const state = type === 'show' ? 1 : 0

  cateMaskState.value = 2
  setTimeout(() => {
    cateMaskState.value = state
  }, timer)
}

// 分类点击
const handleCateChange = (item: CategoryTreeNode) => {
  searchParam.value.productCategoryId = item.id
  handleToggleCateMask()

  uni.pageScrollTo({
    duration: 300,
    scrollTop: 0,
  })
  loadData('refresh')
  uni.showLoading({ title: '正在加载' })
}

// 跳转商品详情
const handleNavToDetail = (item: PmsProduct) => {
  uni.navigateTo({
    url: `/pages/product/product?id=${item.id}`,
  })
}
const handleProductImageError = (item: PmsProduct) => {
  item.pic = PRODUCT_IMAGE_FALLBACK
  item.albumPics = PRODUCT_IMAGE_FALLBACK
}

// 跳转到搜索页
const handleNavToSearch = () => {
  uni.navigateTo({
    url: '/pages/product/search',
  })
}

// 清空分类筛选
const handleClearCate = () => {
  searchParam.value.productCategoryId = undefined
  handleToggleCateMask()
  uni.pageScrollTo({
    duration: 300,
    scrollTop: 0,
  })
  loadData('refresh')
  uni.showLoading({ title: '正在加载' })
}

// 阻止事件冒泡
const stopPrevent = () => {}
</script>

<style lang="scss">
page {
  background: $page-color-base;
}
</style>

<style lang="scss" scoped>
.desktop-breadcrumb,
.desktop-category-panel {
  display: none;
}

@media screen and (min-width: 768px) {
  .content {
    width: min(1200px, calc(100% - 48px));
    margin: 0 auto;
    padding: 18px 0 64px;
    background: #f5f6f7;
  }

  .search-bar {
    position: relative;
    inset: auto;
    width: 100%;
    height: 64px;
    margin: 0;
    padding: 0 20px;
    border: 1px solid #e5e5e5;
    background: #fff;
  }

  .search-input-wrap {
    height: 42px;
    padding: 0 16px;
    border: 2px solid #e1251b;
    border-radius: 2px;
    background: #fff;
  }

  .search-text { font-size: 14px; }
  .cate-btn { display: none; }

  .navbar {
    position: relative;
    inset: auto;
    width: 100%;
    height: 48px;
    margin: 12px 0 0;
    border: 1px solid #e5e5e5;
    box-shadow: none;
  }

  .navbar .nav-item {
    flex: 0 0 128px;
    font-size: 14px;
  }

  .navbar .nav-item.current::after {
    width: 56px;
    border-bottom: 3px solid #e1251b;
  }

  .desktop-breadcrumb {
    display: flex;
    align-items: center;
    gap: 9px;
    min-height: 46px;
    color: #777;
    font-size: 13px;
  }

  .desktop-breadcrumb strong { color: #333; }
  .crumb-arrow { color: #aaa; font-size: 18px; }
  .result-count { margin-left: auto; }

  .catalog-layout {
    display: grid;
    grid-template-columns: 190px minmax(0, 1fr);
    gap: 14px;
    align-items: start;
  }

  .desktop-category-panel {
    display: block;
    border: 1px solid #e5e5e5;
    background: #fff;
  }

  .category-panel-title {
    height: 42px;
    padding: 0 14px;
    border-bottom: 1px solid #e5e5e5;
    color: #fff;
    background: #333;
    font-size: 14px;
    font-weight: 700;
    line-height: 42px;
  }

  .desktop-category-group {
    display: grid;
    gap: 2px;
    padding: 13px 14px;
    border-bottom: 1px solid #eee;
  }

  .desktop-category-group strong {
    margin-bottom: 5px;
    color: #333;
    font-size: 13px;
  }

  .desktop-category-group button,
  .reset-category {
    min-height: 28px;
    padding: 0;
    border: 0;
    color: #666;
    text-align: left;
    background: transparent;
    font-size: 12px;
    cursor: pointer;
  }

  .desktop-category-group button:hover,
  .desktop-category-group button.active,
  .reset-category { color: #e1251b; }
  .reset-category { margin: 10px 14px 14px; }

  .goods-list {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 0;
    padding: 0;
    border: 1px solid #e5e5e5;
    background: #fff;
  }

  .goods-list .goods-item {
    width: auto;
    min-width: 0;
    margin: 0;
    padding: 16px 14px 18px;
    border-right: 1px solid #eee;
    border-bottom: 1px solid #eee;
    cursor: pointer;
    transition: box-shadow 160ms ease;
  }

  .goods-list .goods-item:nth-child(2n + 1) { margin-right: 0; }
  .goods-list .goods-item:hover { position: relative; z-index: 1; box-shadow: 0 0 0 1px #e1251b inset; }

  .goods-list .image-wrapper {
    width: 100%;
    height: auto;
    aspect-ratio: 1 / 1;
    border-radius: 0;
    background: #f7f7f7;
  }

  .goods-list .image-wrapper image { object-fit: cover; }
  .goods-list .title { margin-top: 12px; color: #333; font-size: 14px; line-height: 22px; }
  .goods-list .title2 { height: 38px; margin-top: 4px; color: #999; font-size: 12px; line-height: 19px; }
  .goods-list .price-box { padding: 8px 0 0; color: #999; font-size: 11px; }
  .goods-list .price { color: #e1251b; font-size: 18px; font-weight: 700; }
  .goods-list .price::before { font-size: 12px; }
  .loading-more { padding: 24px; font-size: 13px; }
}

@media screen and (min-width: 1280px) {
  .goods-list { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}
</style>

<style lang="scss">
/* H5 desktop storefront layout; native app and mini-program keep the original layout. */
/* #ifdef H5 */
@media screen and (min-width: 768px) {
  .content {
    width: min(1200px, calc(100% - 64px));
    margin: 0 auto;
    padding-top: 116px;
  }

  .search-bar {
    position: relative;
    top: auto;
    left: auto;
    width: min(1200px, calc(100% - 64px));
    height: 64px;
    margin: 18px auto 0;
    padding: 0;
    border-radius: 6px;
  }

  .search-input-wrap { height: 46px; padding: 0 18px; border: 1px solid #e1e6ed; border-radius: 6px; background: #fff; }
  .search-text { font-size: 15px; }
  .cate-btn { margin-left: 18px; font-size: 25px; }

  .navbar {
    position: relative;
    top: auto;
    left: auto;
    width: min(1200px, calc(100% - 64px));
    height: 54px;
    margin: 0 auto 18px;
    border: 1px solid #e5e9ef;
    box-shadow: none;
  }

  .navbar .nav-item { flex: 0 0 150px; font-size: 15px; }
  .navbar .nav-item.current:after { width: 72px; border-bottom-width: 3px; }

  .goods-list {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 22px;
    padding: 24px;
    border: 1px solid #e5e9ef;
    border-radius: 8px;
  }

  .goods-list .goods-item { width: auto; min-width: 0; padding-bottom: 12px; }
  .goods-list .goods-item:nth-child(2n + 1) { margin-right: 0; }
  .goods-list .image-wrapper { height: auto; aspect-ratio: 1 / 1; background: #f5f7fa; }
  .goods-list .title { margin-top: 10px; font-size: 17px; line-height: 1.5; }
  .goods-list .title2 { height: 42px; font-size: 13px; line-height: 21px; }
  .goods-list .price { font-size: 18px; }
  .goods-list .price-box { font-size: 13px; }
}
/* #endif */
</style>

<style lang="scss" scoped>
.content {
  background: $page-color-base;
  padding-top: 156rpx;
}

// 搜索栏
.search-bar {
  position: fixed;
  left: 0;
  top: var(--window-top);
  width: 100%;
  height: 80rpx;
  padding: 0 30rpx;
  background: #fff;
  z-index: 10;
  display: flex;
  align-items: center;
}

.search-input-wrap {
  flex: 1;
  display: flex;
  align-items: center;
  height: 64rpx;
  padding: 0 20rpx;
  background: #f5f5f5;
  border-radius: 32rpx;

  .icon-sousuo {
    font-size: 28rpx;
    color: #999;
    margin-right: 10rpx;
  }
}

.search-text {
  font-size: 26rpx;
  color: #999;
}

.cate-btn {
  margin-left: 16rpx;
  font-size: 44rpx;
  color: $font-color-dark;
}

// 顶部导航栏
.navbar {
  position: fixed;
  left: 0;
  top: calc(var(--window-top) + 80rpx); /* 搜索栏高度偏移 */
  display: flex;
  width: 100%;
  height: 80rpx;
  background: #fff;
  box-shadow: 0 2rpx 10rpx rgba(0, 0, 0, 0.06);
  z-index: 10;

  .nav-item {
    flex: 1;
    display: flex;
    justify-content: center;
    align-items: center;
    height: 100%;
    font-size: 30rpx;
    color: $font-color-dark;
    position: relative;

    &.current {
      color: $base-color;

      &:after {
        content: '';
        position: absolute;
        left: 50%;
        bottom: 0;
        transform: translateX(-50%);
        width: 120rpx;
        height: 0;
        border-bottom: 4rpx solid $base-color;
      }
    }
  }

  .p-box {
    display: flex;
    flex-direction: column;

    .yticon {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 30rpx;
      height: 14rpx;
      line-height: 1;
      margin-left: 4rpx;
      font-size: 26rpx;
      color: #888;

      &.active {
        color: $base-color;
      }
    }

    .xia {
      transform: scaleY(-1);
    }
  }
}

// 分类面板
.cate-mask {
  position: fixed;
  left: 0;
  top: calc(var(--window-top) + 80rpx);
  bottom: 0;
  width: 100%;
  background: rgba(0, 0, 0, 0);
  z-index: 95;
  transition: 0.3s;

  .cate-content {
    width: 630rpx;
    height: 100%;
    background: #fff;
    float: right;
    transform: translateX(100%);
    transition: 0.3s;
    display: flex;
    flex-direction: column;
  }

  &.none {
    display: none;
  }

  &.show {
    background: rgba(0, 0, 0, 0.4);

    .cate-content {
      transform: translateX(0);
    }
  }
}

// 分类面板头部
.cate-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  height: 88rpx;
  padding: 0 30rpx;
  border-bottom: 1rpx solid #f0f0f0;
}

.cate-title {
  font-size: 30rpx;
  font-weight: bold;
  color: #303133;
}

.cate-clear {
  font-size: 26rpx;
  color: $base-color;
  padding: 6rpx 20rpx;
  border: 1rpx solid $base-color;
  border-radius: 24rpx;
}

// 分类列表
.cate-list {
  display: flex;
  flex-direction: column;
  height: 100%;

  .cate-item {
    display: flex;
    align-items: center;
    height: 90rpx;
    padding-left: 30rpx;
    font-size: 28rpx;
    color: #555;
    position: relative;
  }

  .two {
    height: 64rpx;
    color: #303133;
    font-size: 30rpx;
    background: #f8f8f8;
  }

  .active {
    color: $base-color;
  }
}

// 商品列表
.goods-list {
  display: flex;
  flex-wrap: wrap;
  padding: 0 30rpx;
  background: #fff;

  .goods-item {
    display: flex;
    flex-direction: column;
    width: 48%;
    padding-bottom: 40rpx;

    &:nth-child(2n + 1) {
      margin-right: 4%;
    }
  }

  .image-wrapper {
    width: 100%;
    height: 330rpx;
    border-radius: 3px;
    overflow: hidden;

    image {
      width: 100%;
      height: 100%;
      opacity: 1;
    }
  }

  .title {
    font-size: $font-lg;
    color: $font-color-dark;
    line-height: 80rpx;
  }

  .title2 {
    font-size: $font-sm;
    color: $font-color-light;
    line-height: 40rpx;
    height: 80rpx;
    overflow: hidden;
    text-overflow: ellipsis;
    display: block;
  }

  .price-box {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-right: 10rpx;
    font-size: 24rpx;
    color: $font-color-light;
  }

  .price {
    font-size: $font-lg;
    color: $uni-color-primary;
    line-height: 1;

    &:before {
      content: '￥';
      font-size: 26rpx;
    }
  }
}

// 加载状态
.loading-more {
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 30rpx;
  font-size: 28rpx;
  color: #999;
}
</style>

<style lang="scss" scoped>
/* Keep desktop rules last: this legacy page defines its mobile rules in a later scoped block. */
@media screen and (min-width: 768px) {
  .content {
    width: min(1200px, calc(100% - 48px));
    margin: 0 auto;
    padding: 18px 0 64px;
  }

  .search-bar {
    position: relative;
    inset: auto;
    width: 100%;
    height: 64px;
    margin: 0;
    padding: 0 20px;
  }

  .search-input-wrap {
    height: 42px;
    padding: 0 16px;
    border: 2px solid #e1251b;
    border-radius: 2px;
    background: #fff;
  }

  .search-text { font-size: 14px; }
  .cate-btn { display: none; }

  .navbar {
    position: relative;
    inset: auto;
    width: 100%;
    height: 48px;
    margin: 12px 0 0;
  }

  .navbar .nav-item { flex: 0 0 128px; font-size: 14px; }
  .navbar .nav-item.current::after { width: 56px; border-bottom-width: 3px; }

  .goods-list {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 0;
    padding: 0;
  }

  .goods-list .goods-item {
    width: auto;
    min-width: 0;
    margin: 0;
    padding: 16px 14px 18px;
  }

  .goods-list .goods-item:nth-child(2n + 1) { margin-right: 0; }
  .goods-list .image-wrapper { width: 100%; height: auto; aspect-ratio: 1 / 1; border-radius: 0; }
  .goods-list .title { margin-top: 12px; font-size: 14px; line-height: 22px; }
  .goods-list .title2 { height: 38px; margin-top: 4px; font-size: 12px; line-height: 19px; }
  .goods-list .price-box { padding: 8px 0 0; font-size: 11px; }
  .goods-list .price { font-size: 18px; }
  .goods-list .price::before { font-size: 12px; }
  .loading-more { padding: 24px; font-size: 13px; }
}

@media screen and (min-width: 1280px) {
  .goods-list { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}
</style>
