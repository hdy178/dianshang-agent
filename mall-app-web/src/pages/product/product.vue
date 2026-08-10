<template>
  <view class="container">
    <view class="desktop-product-breadcrumb">
      <text @click="handleGoHome">首页</text><text>›</text><text>电脑办公</text><text>›</text><strong>{{ product.name || '商品详情' }}</strong>
    </view>
    <!-- 鑷畾涔夊鑸爮 -->
    <view class="custom-navbar" :style="{ background: navBgColor }">
      <view class="status-bar" :style="{ height: statusBarHeight + 'px' }"></view>
      <view class="navbar-content">
        <view class="nav-back" @click="handleGoBack">
          <view class="back-arrow" :style="{ borderColor: navIconColor }"></view>
        </view>
        <text class="nav-title" :style="{ opacity: navTitleOpacity }">商品详情</text>
      </view>
    </view>

    <!-- 鍗犱綅鍖哄煙锛岄槻姝㈠唴瀹硅瀵艰埅鏍忛伄鎸?-->
    <!-- 杞挱鍥炬湰韬渶瑕侀《鍒版渶涓婇潰锛屽鑸爮瑕嗙洊鍏朵笂 -->
    <!-- 涓嶉渶瑕佸崰浣嶏紝鍥犱负杞挱鍥鹃渶瑕佷粠椤堕儴寮€濮嬫樉绀?-->

    <view class="product-overview">
      <!-- 杞挱鍥?-->
      <view class="carousel">
      <swiper indicator-dots circular :duration="400">
        <swiper-item class="swiper-item" v-for="(item, index) in imgList" :key="index">
          <view class="image-wrapper">
          <image :src="item" class="loaded" mode="aspectFill" @error="handleGalleryImageError(index)"></image>
          </view>
        </swiper-item>
      </swiper>
      </view>

      <!-- 鍟嗗搧鍩烘湰淇℃伅 -->
      <view class="introduce-section">
      <text class="title">{{ product.name }}</text
      ><br />
      <text class="title2">{{ product.subTitle }}</text>
      <view class="price-box">
        <text class="price-tip">¥</text>
        <text class="price">{{ product.price }}</text>
        <text class="m-price">¥{{ product.originalPrice }}</text>
      </view>
      <view class="bot-row">
        <text>销量: {{ product.sale }}</text>
        <text>库存: {{ product.stock }}</text>
        <text>浏览量: 768</text>
      </view>
      <view class="desktop-purchase-panel">
        <view class="purchase-row">
          <text class="purchase-label">配送</text>
          <text>现货，预计 24 小时内发出</text>
        </view>
        <view class="purchase-row">
          <text class="purchase-label">数量</text>
          <view class="quantity-stepper" aria-label="购买数量">
            <button :disabled="purchaseQuantity <= 1" aria-label="减少数量" @click="decreaseQuantity">-</button>
            <text data-testid="purchase-quantity">{{ purchaseQuantity }}</text>
            <button data-testid="quantity-increase" :disabled="purchaseQuantity >= availableStock" aria-label="增加数量" @click="increaseQuantity">+</button>
          </view>
          <text class="stock-hint">库存 {{ availableStock }} 件</text>
        </view>
        <view class="desktop-purchase-actions">
          <button class="desktop-buy-now" :disabled="addingToCart || availableStock <= 0" @click="handleBuy">立即购买</button>
          <button data-testid="add-to-cart" class="desktop-add-cart" :disabled="addingToCart || availableStock <= 0" @click="handleAddToCart">
            {{ addingToCart ? '正在加入...' : '加入购物车' }}
          </button>
        </view>
        <view class="purchase-assurance"><text>正品保障</text><text>七天无理由退货</text><text>企业发票</text></view>
      </view>
    </view>
    </view>

    <!-- 鍒嗕韩 -->
    <view class="share-section" @click="handleShare">
      <view class="share-icon">
        <text class="yticon icon-xingxing"></text>
         分享
      </view>
      <text class="tit">分享商品可领取优惠券</text>
      <text class="yticon icon-bangzhu1"></text>
      <view class="share-btn">
        立即分享
        <text class="yticon icon-you"></text>
      </view>
    </view>

    <!-- 鍟嗗搧瑙勬牸銆佸弬鏁般€佷紭鎯犲埜绛?-->
    <view class="c-list">
      <view class="c-row b-b" @click="handleToggleSpec">
        <text class="tit">购买类型</text>
        <view class="con">
          <text class="selected-text" v-for="(sItem, sIndex) in specSelected" :key="sIndex">
            {{ sItem.name }}
          </text>
        </view>
        <text class="yticon icon-you"></text>
      </view>
      <view class="c-row b-b" @click="handleToggleAttr">
        <text class="tit">商品参数</text>
        <view class="con">
          <text class="con t-r">查看</text>
        </view>
        <text class="yticon icon-you"></text>
      </view>
      <view class="c-row b-b" @click="handleToggleCoupon('show')">
        <text class="tit">优惠券</text>
        <text class="con t-r red">领取优惠券</text>
        <text class="yticon icon-you"></text>
      </view>
      <view class="c-row b-b">
        <text class="tit">促销活动</text>
        <view class="con-list">
          <text v-for="item in promotionTipList" :key="item">{{ item }}</text>
        </view>
      </view>
      <view class="c-row b-b">
        <text class="tit">服务</text>
        <view class="bz-list con">
          <text v-for="item in serviceList" :key="item">{{ item }} ✓</text>
        </view>
      </view>
    </view>

    <!-- 璇勪环 -->
    <view class="eva-section">
      <view class="e-header">
        <text class="tit">评价</text>
        <text>(86)</text>
        <text class="tip">好评率 100%</text>
        <text class="yticon icon-you"></text>
      </view>
      <view class="eva-box">
        <image
          class="portrait"
          src="/static/missing-face.png"
          mode="aspectFill"
        ></image>
        <view class="right">
          <text class="name">Leo yo</text>
          <text class="con">商品收到，79元两件，质量不错，试了一下有点瘦，但是加个外套很漂亮，我很喜欢</text>
          <view class="bot">
            <text class="attr">购买类型：标准版</text>
            <text class="time">2019-04-01 19:21</text>
          </view>
        </view>
      </view>
    </view>

    <!-- 鍝佺墝淇℃伅 -->
    <view class="brand-info">
      <view class="d-header">
        <text>品牌信息</text>
      </view>
      <view class="brand-box" @click="handleNavToBrandDetail">
        <view class="image-wrapper">
          <image :src="brand.logo || BRAND_IMAGE_FALLBACK" class="loaded" mode="aspectFit" @error="handleBrandImageError"></image>
        </view>
        <view class="title">
          <text>{{ brand.name }}</text>
          <text>品牌首字母：{{ brand.firstLetter }}</text>
        </view>
      </view>
    </view>

    <!-- 鍥炬枃璇︽儏 -->
    <view class="detail-desc">
      <view class="d-header">
        <text>图文详情</text>
      </view>
      <rich-text :nodes="desc"></rich-text>
    </view>

    <!-- 搴曢儴鎿嶄綔鑿滃崟 -->
    <view class="page-bottom">
      <navigator url="/pages/index/index" open-type="switchTab" class="p-b-btn">
        <text class="yticon icon-xiatubiao--copy"></text>
        <text>首页</text>
      </navigator>
      <navigator url="/pages/cart/cart" open-type="switchTab" class="p-b-btn">
        <text class="yticon icon-gouwuche"></text>
        <text>购物车</text>
      </navigator>
      <view class="p-b-btn" :class="{ active: favorite }" @click="handleToggleFavorite">
        <text class="yticon icon-shoucang"></text>
        <text>收藏</text>
      </view>

      <view class="action-btn-group">
        <button type="primary" class="action-btn no-border buy-now-btn" @click="handleBuy">
          立即购买
        </button>
        <button type="primary" class="action-btn no-border add-cart-btn" @click="handleAddToCart">
          加入购物车
        </button>
      </view>
    </view>

    <view v-if="cartSuccessVisible" class="cart-success-mask" data-testid="cart-success" @click.self="closeCartSuccess">
      <view class="cart-success-dialog" role="dialog" aria-modal="true" aria-labelledby="cart-success-title">
        <view class="success-heading">
          <view class="success-mark">✓</view>
          <view><strong id="cart-success-title">已加入购物车</strong><text>商品已成功加入购物车</text></view>
          <button aria-label="关闭" @click="closeCartSuccess">×</button>
        </view>
        <view class="success-product">
          <image :src="product.pic || PRODUCT_IMAGE_FALLBACK" mode="aspectFit" @error="handleProductImageError"></image>
          <view><strong>{{ product.name }}</strong><text>{{ selectedSpecification }}</text><text>数量 {{ purchaseQuantity }}</text></view>
          <text class="success-price">¥{{ product.price }}</text>
        </view>
        <view class="success-actions">
          <button data-testid="continue-shopping" @click="closeCartSuccess">继续购物</button>
          <button class="go-cart" @click="handleGoCart">去购物车</button>
        </view>
      </view>
    </view>

    <view class="popup spec" :class="specClass" @touchmove.stop.prevent @click="handleToggleSpec">
      <view class="mask"></view>
      <view class="layer attr-content" @click.stop>
        <view class="a-t">
          <image :src="product.pic || PRODUCT_IMAGE_FALLBACK" @error="handleProductImageError"></image>
          <view class="right">
            <text class="price">¥{{ product.price }}</text>
            <text class="stock">库存 {{ product.stock }} 件</text>
            <view class="selected">
              已选规格：
              <text class="selected-text" v-for="(sItem, sIndex) in specSelected" :key="sIndex">
                {{ sItem.name }}
              </text>
            </view>
          </view>
        </view>
        <view v-for="(item, index) in specList" :key="index" class="attr-list">
          <text>{{ item.name }}</text>
          <view class="item-list">
            <template v-for="(childItem, childIndex) in specChildList" :key="childIndex">
              <text
                v-if="childItem.pid === item.id"
                class="tit"
                :class="{ selected: childItem.selected }"
                @click="handleSelectSpec(childIndex, childItem.pid)"
              >
                {{ childItem.name }}
              </text>
            </template>
          </view>
        </view>
        <button class="btn" @click="handleToggleSpec">确定</button>
      </view>
    </view>

    <view class="popup spec" :class="attrClass" @touchmove.stop.prevent @click="handleToggleAttr">
      <view class="mask"></view>
      <view class="layer attr-content no-padding" @click.stop>
        <view class="c-list">
          <view v-for="item in attrList" class="c-row b-b" :key="item.key">
            <text class="tit">{{ item.key }}</text>
            <view class="con">
              <text class="con t-r">{{ item.value }}</text>
            </view>
          </view>
        </view>
      </view>
    </view>

    <view
      class="mask"
      :class="couponState === 0 ? 'none' : couponState === 1 ? 'show' : ''"
      @click="handleToggleCoupon"
    >
      <view class="mask-content" @click.stop.prevent>
        <view
          class="coupon-item"
          v-for="(item, index) in couponList"
          :key="index"
          @click="handleAddCoupon(item)"
        >
          <view class="con">
            <view class="left">
              <text class="title">{{ item.name }}</text>
              <text class="time">{{ formatDateTime(item.endTime) }}</text>
            </view>
            <view class="right">
              <text class="price">{{ item.amount }}</text>
              <text>?{{ item.minPoint }}???</text>
            </view>
          </view>
          <text class="tips">{{ formatCouponUseType(item.useType) }}</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { onLoad, onPageScroll } from '@dcloudio/uni-app'
import { getProductDetailAPI } from '@/apis/product'
import { addCartAPI, getCartListAPI } from '@/apis/cart'
import { getProductCouponListAPI, addMemberCouponAPI } from '@/apis/coupon'
import { createReadHistoryAPI } from '@/apis/memberReadHistory'
import {
  createProductCollectionAPI,
  deleteProductCollectionAPI,
  getProductCollectionDetailAPI,
} from '@/apis/memberProductCollection'
import { useMemberStore } from '@/stores/member'
import type {
  PmsProduct,
  PmsProductAttribute,
  PmsProductAttributeValue,
  PmsSkuStock,
  PmsProductFullReduction,
  PmsProductLadder,
  SpecOption,
  ServiceItem,
  ShareItem,
} from '@/types/product'
import type { PmsBrand } from '@/types/brand'
import type { SmsCoupon } from '@/types/coupon'
import { isLocalCatalogEnabled, localCatalogImage } from '@/utils/catalog'
import { formatDate } from '@/utils/date'
import { BRAND_IMAGE_FALLBACK, PRODUCT_IMAGE_FALLBACK } from '@/utils/image-fallback'
import { getCartQuantity, publishCartCount } from '@/utils/cart-count'

// ===== 瀵艰埅鏍忕浉鍏?=====
const statusBarHeight = ref(0)
const scrollY = ref(0)

// 瀵艰埅鏍忚儗鏅壊锛氬垵濮嬮€忔槑锛屾粴鍔ㄨ秴杩囦竴瀹氳窛绂诲悗娓愬彉涓虹櫧鑹?
const navBgColor = computed(() => {
  const opacity = Math.min(scrollY.value / 200, 1)
  return `rgba(255, 255, 255, ${opacity})`
})

// 瀵艰埅鏍忔爣棰橀€忔槑搴︼細婊氬姩瓒呰繃涓€瀹氳窛绂诲悗鏄剧ず
const navTitleOpacity = computed(() => {
  return Math.min(scrollY.value / 200, 1)
})

// 瀵艰埅鏍忓浘鏍囬鑹诧細鍒濆鐧借壊锛堝湪杞挱鍥句笂锛夛紝婊氬姩鍚庡彉娣辫壊
const navIconColor = computed(() => {
  const progress = Math.min(scrollY.value / 200, 1)
  return progress > 0.5 ? '#333' : '#fff'
})

// ===== 甯搁噺 =====

// 榛樿鏈嶅姟鍒楄〃
const defaultServiceList: ServiceItem[] = [
  { id: 1, name: '无忧退货' },
  { id: 2, name: '快速退款' },
  { id: 3, name: '免费包邮' },
]

// 榛樿鍒嗕韩鍒楄〃
const defaultShareList: ShareItem[] = [
  { type: 1, icon: '/static/temp/share_wechat.png', text: '微信好友' },
  { type: 2, icon: '/static/temp/share_moment.png', text: '朋友圈' },
  { type: 3, icon: '/static/temp/share_qq.png', text: 'QQ好友' },
  { type: 4, icon: '/static/temp/share_qqzone.png', text: 'QQ空间' },
]

// ===== 鐘舵€佸彉閲?=====

// 寮圭獥鐘舵€?
const specClass = ref<'none' | 'show' | 'hide'>('none')
const attrClass = ref<'none' | 'show' | 'hide'>('none')
const couponState = ref(0)

// 鍟嗗搧鏁版嵁
const product = ref<PmsProduct>({} as PmsProduct)
const brand = ref<PmsBrand>({} as PmsBrand)
const imgList = ref<string[]>([])
const desc = ref('')

// 瑙勬牸鐩稿叧
const specList = ref<PmsProductAttribute[]>([])
const specChildList = ref<SpecOption[]>([])
const specSelected = ref<SpecOption[]>([])
const skuStockList = ref<PmsSkuStock[]>([])

// 灞炴€с€佷績閿€銆佹湇鍔?
const attrList = ref<{ key: string; value: string }[]>([])
const promotionTipList = ref<string[]>([])
const serviceList = ref<string[]>([])

// 浼樻儬鍒?
const couponList = ref<SmsCoupon[]>([])

// 鏍煎紡鍖栨椂闂达紙淇濈暀鍒扮锛?
const formatDateTime = (time: string | null | undefined): string => {
  if (!time) return 'N/A'
  const date = new Date(time)
  if (isNaN(date.getTime())) return 'N/A'
  return formatDate(date, 'yyyy-MM-dd hh:mm:ss')
}

// 鏍煎紡鍖栦紭鎯犲埜浣跨敤绫诲瀷
const formatCouponUseType = (useType: number): string => {
  if (useType === 0) return '鍏ㄥ満閫氱敤'
  if (useType === 1) return '鎸囧畾鍒嗙被鍟嗗搧鍙敤'
  if (useType === 2) return '鎸囧畾鍟嗗搧鍙敤'
  return ''
}

const handleGalleryImageError = (index: number) => {
  if (imgList.value[index] !== PRODUCT_IMAGE_FALLBACK) {
    imgList.value[index] = PRODUCT_IMAGE_FALLBACK
  }
}

const handleBrandImageError = () => {
  brand.value.logo = BRAND_IMAGE_FALLBACK
}

const handleProductImageError = () => {
  product.value.pic = PRODUCT_IMAGE_FALLBACK
}

// 鏀惰棌鐘舵€?
const favorite = ref(false)
const purchaseQuantity = ref(1)
const addingToCart = ref(false)
const cartSuccessVisible = ref(false)
const availableStock = computed(() => Math.max(0, Number(getSkuStock()?.stock ?? product.value.stock) || 0))
const selectedSpecification = computed(() => {
  const text = specSelected.value.map((item) => `${item.pname}?${item.name}`).join('?')
  return text || '????'
})
const shareList = ref<ShareItem[]>([])

// 浼氬憳鐘舵€?
const memberStore = useMemberStore()

// ===== 鏁版嵁鍔犺浇 =====

// 鍔犺浇鍟嗗搧璇︽儏鏁版嵁
const loadLocalDetail = (id: number) => {
  const legacyProductIds: Record<number, number> = {
    1001: 910000, 1002: 910001, 1003: 910002, 1004: 910003,
    2001: 910004, 2002: 910005, 2003: 910006, 2004: 910007,
    3001: 910008, 3002: 910009, 3003: 910010, 3004: 910011,
  }
  const productId = legacyProductIds[id] || id
  const localProducts: Record<number, [string, number, number, string, string]> = {
    910000: ['光域 Horizon Pro 14 英寸轻薄本', 6999, 120, '2.8K 高刷屏，32GB 内存，1TB 固态硬盘', localCatalogImage(910000)],
    910001: ['光域 Horizon Air 13 便携本', 4999, 160, '长续航轻量机身，16GB + 1TB', localCatalogImage(910001)],
    910002: ['光域 Horizon Studio 16 创作本', 8999, 80, '专业色域屏，独立显卡', localCatalogImage(910002)],
    910003: ['光域 Horizon Mini 迷你主机', 3599, 200, '小体积桌面主机，双屏输出', localCatalogImage(910003)],
    910004: ['光域 Horizon Tower 游戏台式机', 7999, 70, '高性能显卡，侧透散热机箱', localCatalogImage(910004)],
    910005: ['光域 Horizon Office 商用台式机', 4299, 180, '三年上门服务，预装正版系统', localCatalogImage(910005)],
    910006: ['光域 Horizon Flex 二合一电脑', 6299, 90, '触控翻转屏，手写笔套装', localCatalogImage(910006)],
    910007: ['光域 Horizon EDU 学习本', 3299, 220, '护眼屏与家长管理功能', localCatalogImage(910007)],
    910008: ['光域 View 27 4K 显示器', 1999, 260, '4K IPS，USB-C 一线连接', localCatalogImage(910008)],
    910009: ['光域 View 24 商务显示器', 899, 340, '低蓝光，升降旋转支架', localCatalogImage(910009)],
    910010: ['光域 Print M200 双面打印机', 1299, 150, '自动双面，支持网络打印', localCatalogImage(910010)],
    910011: ['光域 Meet 4K 会议摄像头', 699, 300, '4K 画质，双麦克风降噪', localCatalogImage(910011)],
  }
  const [name, price, stock, subTitle, image] = localProducts[productId] || localProducts[910000]
  const pic = image
  product.value = {
    id: productId,
    brandId: 900001,
    brandName: '光域',
    productCategoryId: productId <= 910007 ? 900001 : 900002,
    productCategoryName: productId <= 910007 ? '电脑整机' : '办公设备',
    name,
    pic,
    albumPics: pic,
    publishStatus: 1,
    newStatus: 1,
    recommandStatus: 1,
    verifyStatus: 1,
    sort: 0,
    price,
    originalPrice: price + 500,
    sale: 1260,
    stock,
    promotionPrice: price,
    promotionType: 1,
    promotionStartTime: '',
    promotionEndTime: '',
    subTitle,
    description: subTitle,
    detailTitle: name,
    detailMobileHtml: `<div style="padding:28px;text-align:center"><h2>${name}</h2><p>${subTitle}</p><img src="${pic}" alt="${name}" /></div>`,
    productSn: `ENT-${productId}`,
    serviceIds: '1,2,3',
    createTime: '',
    updateTime: '',
  }
  brand.value = {
    id: 1,
    name: 'Mall 精选',
    firstLetter: 'M',
    sort: 1,
    factoryStatus: 1,
    showStatus: 1,
    productCount: 16,
    productCommentCount: 3280,
    logo: '/static/icon_home_brand.png',
    bigPic: pic,
    brandStory: 'Mall 精选坚持品质、透明价格与可靠服务。',
    brandDesc: 'Mall 自营精选品牌',
    createTime: '',
  }
  skuStockList.value = [{
    id: productId + 1000,
    skuCode: `SKU-ENT-${productId}-STD`,
    price,
    stock,
    promotionPrice: price,
    spData: '[{"key":"配置","value":"标准版"}]',
    lockStock: 0,
    lowStock: 2,
    pic,
    productId,
    sale: 1260,
  }]
  const localDetail = {
    productAttributeList: [{
      id: 1, name: '配置', type: 0, handAddStatus: 0, inputList: '标准版',
      productAttributeCategoryId: 1, searchType: 0, selectType: 0, relatedStatus: 0, sort: 0,
    }, {
      id: 2, name: '核心配置', type: 1, handAddStatus: 0, inputList: '',
      productAttributeCategoryId: 1, searchType: 0, selectType: 0, relatedStatus: 0, sort: 1,
    }],
    productAttributeValueList: [{ id: 1, productAttributeId: 2, productId: id, value: subTitle }],
    productLadderList: [],
    productFullReductionList: [],
  }
  imgList.value = []
  serviceList.value = []
  specList.value = []
  specChildList.value = []
  specSelected.value = []
  attrList.value = []
  promotionTipList.value = []
  initImgList()
  initServiceList()
  initSpecList(localDetail)
  initAttrList(localDetail)
  initPromotionTipList(localDetail)
  initProductDesc()
  saveReadHistory()
  initProductCollection()
}

const loadData = async (id: number) => {
  if (!id) return

  try {
    const res = await getProductDetailAPI(id)
    if (res.data) {
      const data = res.data
      product.value = data.product
      skuStockList.value = data.skuStockList
      brand.value = data.brand

      if (!product.value.originalPrice) {
        product.value.originalPrice = product.value.price
      }

      initImgList()
      initServiceList()
      initSpecList(data)
      initAttrList(data)
      initPromotionTipList(data)
      initProductDesc()
      saveReadHistory()
      initProductCollection()
      return
    }
  } catch (error) {
    console.error('加载商品详情失败:', error)
  }

  if (isLocalCatalogEnabled()) {
    loadLocalDetail(id)
  }
}

// ===== onLoad =====

// 椤甸潰鍔犺浇
onLoad((options) => {
  // 鑾峰彇鐘舵€佹爮楂樺害
  const systemInfo = uni.getSystemInfoSync()
  statusBarHeight.value = systemInfo.statusBarHeight || 0

  const id = options?.id ? Number(options.id) : 0
  shareList.value = defaultShareList
  loadData(id)
})

// 鐩戝惉椤甸潰婊氬姩
onPageScroll((e: { scrollTop: number }) => {
  scrollY.value = e.scrollTop
})

// ===== 鍒濆鍖栨柟娉?=====

// 鍒濆鍖栬疆鎾浘鍒楄〃
const initImgList = () => {
  imgList.value = []
  const tempPics = product.value.albumPics?.split(',') || []
  tempPics.unshift(product.value.pic)
  for (const item of tempPics) {
    if (item != null && item !== '') {
      imgList.value.push(item)
    }
  }
  if (imgList.value.length === 0) {
    imgList.value.push(PRODUCT_IMAGE_FALLBACK)
  }
}

// 鍒濆鍖栨湇鍔″垪琛?
const initServiceList = () => {
  const serviceIds = product.value.serviceIds || ''
  for (const item of defaultServiceList) {
    if (serviceIds.indexOf(String(item.id)) !== -1) {
      serviceList.value.push(item.name)
    }
  }
}

// 鍒濆鍖栧晢鍝佽鏍?
const initSpecList = (data: any) => {
  const { productAttributeList, productAttributeValueList } = data

  for (const item of productAttributeList) {
    if (item.type === 0) {
      // 瑙勬牸灞炴€?
      specList.value.push({
        id: item.id,
        name: item.name,
        type: item.type,
        handAddStatus: item.handAddStatus,
        inputList: item.inputList,
        productAttributeCategoryId: item.productAttributeCategoryId,
        searchType: item.searchType,
        selectType: item.selectType,
        relatedStatus: item.relatedStatus,
        sort: item.sort,
      })

      if (item.handAddStatus === 1) {
        // 鏀寔鎵嬪姩鏂板
        const filterValueList = productAttributeValueList.filter(
          (v: PmsProductAttributeValue) => v.productAttributeId === item.id,
        )
        const inputList = filterValueList[0]?.value?.split(',') || []
        for (const val of inputList) {
          specChildList.value.push({ pid: item.id, pname: item.name, name: val })
        }
      } else if (item.handAddStatus === 0) {
        // 涓嶆敮鎸佹墜鍔ㄦ柊澧?
        const inputList = item.inputList?.split(',') || []
        for (const val of inputList) {
          specChildList.value.push({ pid: item.id, pname: item.name, name: val })
        }
      }
    }
  }

  // 鏍规嵁SKU绛涢€夊彲鐢ㄨ鏍?
  const availAbleSpecSet = new Set<string>()
  for (const sku of skuStockList.value) {
    try {
      const spDataArr = JSON.parse(sku.spData)
      for (const sp of spDataArr) {
        availAbleSpecSet.add(sp.value)
      }
    } catch (e) {
      console.error('瑙ｆ瀽spData澶辫触:', e, sku.spData)
    }
  }

  specChildList.value = specChildList.value.filter((item) => availAbleSpecSet.has(item.name))

  // 瑙勬牸榛樿閫変腑绗竴鏉?
  specList.value.forEach((item) => {
    for (const cItem of specChildList.value) {
      if (cItem.pid === item.id) {
        cItem.selected = true
        specSelected.value.push(cItem)
        changeSpecInfo()
        break
      }
    }
  })
}

// 鍒濆鍖栧晢鍝佸弬鏁?
const initAttrList = (data: any) => {
  const { productAttributeList, productAttributeValueList } = data

  for (const item of productAttributeList) {
    if (item.type === 1) {
      // 鍙傛暟灞炴€?
      const filterValueList = productAttributeValueList.filter(
        (v: PmsProductAttributeValue) => v.productAttributeId === item.id,
      )
      const value = filterValueList[0]?.value || ''
      attrList.value.push({ key: item.name, value })
    }
  }
}

// 鍒濆鍖栦績閿€娲诲姩淇℃伅
const initPromotionTipList = (data: any) => {
  const promotionType = product.value.promotionType

  if (promotionType === 0) {
    promotionTipList.value.push('无优惠')
  } else if (promotionType === 1) {
    promotionTipList.value.push('单品优惠')
  } else if (promotionType === 2) {
    promotionTipList.value.push('会员优惠')
  } else if (promotionType === 3) {
    promotionTipList.value.push('多买优惠')
    for (const item of data.productLadderList || []) {
      promotionTipList.value.push(`满${item.count}件打${item.discount * 10}折`)
    }
  } else if (promotionType === 4) {
    promotionTipList.value.push('满减优惠')
    for (const item of data.productFullReductionList || []) {
      promotionTipList.value.push(`满${item.fullPrice}元减${item.reducePrice}元`)
    }
  } else if (promotionType === 5) {
    promotionTipList.value.push('限时优惠')
  }
}

const initProductDesc = () => {
  const title = product.value.detailTitle || product.value.name || '商品详情'
  const description = product.value.description || product.value.subTitle || '精选商品，品质保障。'
  let rawhtml = product.value.detailMobileHtml || `<p>${description}</p>`

  // Some catalog records contain text-only detail HTML. Complete it with the
  // same product image used by the home page and product gallery.
  if (!/<img\b/i.test(rawhtml) && product.value.pic) {
    rawhtml = `${rawhtml}<div class="product-detail-image"><img src="${product.value.pic}" alt="${title}" /></div>`
  }


  // #ifdef H5
  const tempNode = document.createElement('div')
  tempNode.innerHTML = rawhtml
  const imgs = tempNode.getElementsByTagName('img')
  for (let i = 0; i < imgs.length; i++) {
    ;(imgs[i] as HTMLElement).style.width = '100%'
    ;(imgs[i] as HTMLElement).style.height = 'auto'
    ;(imgs[i] as HTMLElement).style.display = 'block'
  }
  desc.value = tempNode.innerHTML
  // #endif

  // #ifndef H5
  desc.value = rawhtml
  // #endif
}

// ===== 涓氬姟鏂规硶 =====

// 淇濆瓨娴忚璁板綍
const saveReadHistory = () => {
  if (memberStore.hasLogin) {
    void createReadHistoryAPI({
      productId: product.value.id,
      productName: product.value.name,
      productPic: product.value.pic,
      productPrice: String(product.value.price),
      productSubTitle: product.value.subTitle,
    }).catch(() => undefined)
  }
}

// 鍒濆鍖栨敹钘忕姸鎬?
const initProductCollection = async () => {
  if (memberStore.hasLogin) {
    try {
      const res = await getProductCollectionDetailAPI({ productId: product.value.id })
      favorite.value = res.data != null
    } catch {
      favorite.value = false
    }
  }
}

// 瑙勬牸鏀瑰彉鏃舵洿鏂板晢鍝佷俊鎭?
const changeSpecInfo = () => {
  const skuStock = getSkuStock()
  if (skuStock) {
    product.value.originalPrice = skuStock.price
    if (product.value.promotionType === 1) {
      // 鍗曞搧浼樻儬浣跨敤淇冮攢浠凤紝SKU娌℃湁淇冮攢浠锋椂浣跨敤鍟嗗搧鏈韩鐨勪績閿€浠?
      product.value.price = skuStock.promotionPrice ?? skuStock.price
    } else {
      product.value.price = skuStock.price
    }
    product.value.stock = skuStock.stock
  }
}

// 鑾峰彇褰撳墠閫変腑鐨凷KU
const getSkuStock = (): PmsSkuStock | null => {
  for (const sku of skuStockList.value) {
    const spDataArr = JSON.parse(sku.spData)
    const availAbleSpecSet = new Map<string, string>()
    for (const sp of spDataArr) {
      availAbleSpecSet.set(sp.key, sp.value)
    }

    let correctCount = 0
    for (const item of specSelected.value) {
      const value = availAbleSpecSet.get(item.pname)
      if (value != null && value === item.name) {
        correctCount++
      }
    }

    if (correctCount === specSelected.value.length) {
      return sku
    }
  }
  return null
}

// ===== 浜嬩欢澶勭悊鏂规硶 =====

// 杩斿洖涓婁竴椤?
const handleGoBack = () => {
  uni.navigateBack({ delta: 1 })
}

const handleGoHome = () => uni.switchTab({ url: '/pages/index/index' })
const handleGoCart = () => uni.switchTab({ url: '/pages/cart/cart' })
const closeCartSuccess = () => { cartSuccessVisible.value = false }
const decreaseQuantity = () => { purchaseQuantity.value = Math.max(1, purchaseQuantity.value - 1) }
const increaseQuantity = () => { purchaseQuantity.value = Math.min(availableStock.value, purchaseQuantity.value + 1) }

// 鍒囨崲瑙勬牸寮圭獥
const handleToggleSpec = () => {
  if (specClass.value === 'show') {
    specClass.value = 'hide'
    setTimeout(() => {
      specClass.value = 'none'
    }, 250)
  } else if (specClass.value === 'none') {
    specClass.value = 'show'
  }
}

// 鍒囨崲灞炴€у脊绐?
const handleToggleAttr = () => {
  if (attrClass.value === 'show') {
    attrClass.value = 'hide'
    setTimeout(() => {
      attrClass.value = 'none'
    }, 250)
  } else if (attrClass.value === 'none') {
    attrClass.value = 'show'
  }
}

const handleToggleCoupon = async (type?: string) => {
  try {
    const res = await getProductCouponListAPI(String(product.value.id))
    couponList.value = res.data || []

    if (!couponList.value || couponList.value.length === 0) {
      uni.showToast({
        title: '暂无可领优惠券',
        icon: 'none',
      })
      return
    }

    const timer = type === 'show' ? 10 : 300
    const state = type === 'show' ? 1 : 0
    couponState.value = 2
    setTimeout(() => {
      couponState.value = state
    }, timer)
  } catch (error) {
    console.error('获取优惠券列表失败:', error)
  }
}

const handleSelectSpec = (index: number, pid: number) => {
  const list = specChildList.value
  list.forEach((item) => {
    if (item.pid === pid) {
      item.selected = false
    }
  })

  list[index].selected = true

  specSelected.value = []
  list.forEach((item) => {
    if (item.selected) {
      specSelected.value.push(item)
    }
  })

  changeSpecInfo()
}

// ?????
const handleAddCoupon = async (coupon: SmsCoupon) => {
  handleToggleCoupon()
  try {
    await addMemberCouponAPI(String(coupon.id))
    uni.showToast({
      title: '????????',
      duration: 2000,
    })
  } catch (error) {
    console.error('???????:', error)
  }
}

// ??
const handleShare = () => {
  uni.showToast({
    title: '???????',
    icon: 'none',
  })
}

// ?? / ????
const handleToggleFavorite = async () => {
  if (!memberStore.hasLogin) {
    handleCheckLogin()
    return
  }

  try {
    if (favorite.value) {
      await deleteProductCollectionAPI({ productId: product.value.id })
      uni.showToast({ title: "??????", icon: "none" })
    } else {
      await createProductCollectionAPI({
        productId: product.value.id,
        productName: product.value.name,
        productPic: product.value.pic,
        productPrice: String(product.value.price),
        productSubTitle: product.value.subTitle,
      })
      uni.showToast({ title: "????", icon: "none" })
    }
    favorite.value = !favorite.value
  } catch (error) {
    console.error("??????:", error)
  }
}

// ????
const handleBuy = async () => {
  await handleAddToCart()
  if (cartSuccessVisible.value) handleGoCart()
}

// ?????
const handleAddToCart = async () => {
  if (!memberStore.hasLogin) {
    handleCheckLogin()
    return
  }

  const skuStock = getSkuStock()
  if (!skuStock) {
    uni.showToast({ title: "?????", icon: "none" })
    return
  }

  if (skuStock.stock <= 0 || purchaseQuantity.value > skuStock.stock) {
    uni.showToast({ title: "??????????", icon: "none" })
    return
  }

  addingToCart.value = true
  try {
    await addCartAPI({
      price: product.value.price,
      productAttr: skuStock.spData,
      productBrand: product.value.brandName,
      productCategoryId: product.value.productCategoryId,
      productId: product.value.id,
      productName: product.value.name,
      productPic: product.value.pic,
      productSkuCode: skuStock.skuCode,
      productSkuId: skuStock.id,
      productSn: product.value.productSn,
      productSubTitle: product.value.subTitle,
      quantity: purchaseQuantity.value,
    })
    const cartResponse = await getCartListAPI()
    publishCartCount(getCartQuantity(cartResponse.data))
    cartSuccessVisible.value = true
  } catch {
    cartSuccessVisible.value = false
  } finally {
    addingToCart.value = false
  }
}

// ????
const handleNavToBrandDetail = () => {
  const id = brand.value.id
  uni.navigateTo({ url: `/pages/brand/brandDetail?id=${id}` })
}

// ????
const handleCheckLogin = () => {
  uni.showModal({
    title: "??",
    content: "??????????????",
    confirmText: "???",
    cancelText: "??",
    success: (res) => {
      if (res.confirm) {
        uni.navigateTo({ url: "/pages/public/login" })
      }
    },
  })
}
</script>

<style lang="scss">
page {
  background: $page-color-base;
  padding-bottom: calc(160rpx + env(safe-area-inset-bottom));
}
</style>

<style scoped>
.desktop-product-breadcrumb,
.desktop-purchase-panel,
.cart-success-mask { display: none; }

@media screen and (min-width: 768px) {
  .container { width: min(1200px, calc(100% - 48px)); min-height: 720px; margin: 0 auto; padding: 20px 0 64px; color: #262626; }
  .custom-navbar, .page-bottom { display: none; }
  .desktop-product-breadcrumb { display: flex; align-items: center; gap: 10px; height: 34px; overflow: hidden; color: #777; font-size: 12px; white-space: nowrap; }
  .desktop-product-breadcrumb text:first-child { color: #e1251b; cursor: pointer; }
  .desktop-product-breadcrumb strong { overflow: hidden; text-overflow: ellipsis; font-weight: 400; }
  .product-overview { display: grid; grid-template-columns: minmax(360px, 440px) minmax(0, 1fr); gap: 32px; min-height: 500px; padding: 28px; border-top: 1px solid #eee; background: #fff; }
  .carousel { width: 100%; height: 440px; border: 1px solid #eee; background: #fafafa; }
  .carousel :deep(swiper), .carousel :deep(.uni-swiper-wrapper), .carousel :deep(.uni-swiper-slide-frame) { height: 100% !important; }
  .carousel .swiper-item { height: 100% !important; }
  .carousel .swiper-item image { width: 100% !important; height: 100% !important; object-fit: contain !important; }
  .introduce-section { min-width: 0; overflow: hidden; padding: 8px 0 0; }
  .introduce-section .title { display: block; height: auto; line-height: 1.45; font-size: 23px; font-weight: 700; overflow-wrap: anywhere; word-break: break-word; }
  .introduce-section .title2 { display: block; height: auto; margin-top: 8px; line-height: 1.5; color: #e4393c; font-size: 14px; overflow-wrap: anywhere; word-break: break-word; }
  .introduce-section .price-box { height: auto; margin-top: 18px; padding: 18px 16px; background: #f6f6f6; }
  .introduce-section .price-tip { font-size: 17px; }
  .introduce-section .price { font-size: 30px; font-weight: 800; }
  .introduce-section .m-price { font-size: 13px; }
  .introduce-section .bot-row { min-height: 46px; height: auto; border-bottom: 1px solid #eee; font-size: 12px; flex-wrap: wrap; gap: 8px 18px; }
  .introduce-section .bot-row text { flex: none; margin-right: 0; }
  .desktop-purchase-panel { display: block; min-width: 0; padding-top: 18px; }
  .purchase-row { display: grid; grid-template-columns: 62px minmax(0, 1fr); gap: 12px; align-items: center; min-height: 42px; color: #555; font-size: 13px; }
  .purchase-label { width: auto; flex: 0 0 auto; color: #888; }
  .quantity-stepper { display: grid; grid-template-columns: 32px 44px 32px; height: 32px; justify-self: start; border: 1px solid #ccc; }
  .quantity-stepper button, .quantity-stepper text { display: grid; place-items: center; min-width: 0; height: 30px; margin: 0; padding: 0; border-radius: 0; line-height: 30px; font-size: 15px; }
  .quantity-stepper button { color: #555; background: #f5f5f5; }
  .quantity-stepper button:disabled { color: #bbb; }
  .quantity-stepper text { border-right: 1px solid #ccc; border-left: 1px solid #ccc; background: #fff; }
  .stock-hint { margin-left: 0; color: #999; font-size: 12px; }
  .desktop-purchase-actions { display: flex; flex-wrap: wrap; gap: 12px; margin: 22px 0 16px 62px; }
  .desktop-purchase-actions button { width: 148px; height: 46px; margin: 0; border: 1px solid #e1251b; border-radius: 2px; line-height: 44px; font-size: 16px; font-weight: 700; }
  .desktop-buy-now { color: #e1251b; background: #fff1f1; }
  .desktop-add-cart { color: #fff; background: #e1251b; }
  .desktop-purchase-actions button:disabled { border-color: #ccc; color: #999; background: #eee; }
  .purchase-assurance { display: flex; flex-wrap: wrap; gap: 8px 22px; margin-left: 62px; color: #777; font-size: 12px; overflow-wrap: anywhere; }
  .purchase-assurance text::before { content: '✓'; margin-right: 5px; color: #e1251b; font-weight: 700; }
  .share-section { margin-top: 16px; border: 1px solid #f5d8dc; }
  .c-list, .eva-section, .brand-info, .detail-desc { margin-top: 14px; border: 1px solid #eee; }
  .c-list .c-row { min-height: 52px; padding: 10px 22px; }
  .eva-section { padding: 18px 24px; }
  .brand-info .brand-box { min-width: 0; gap: 18px; padding: 20px 32px; }
  .brand-info .title { min-width: 0; overflow-wrap: anywhere; word-break: break-word; }
  .detail-desc { background: #fff; }
  .detail-desc :deep(p) { margin: 0; padding: 14px 22px; color: #555; line-height: 1.7; }
  .detail-desc :deep(.product-detail-image) { padding: 0 22px 24px; }
  .detail-desc :deep(img) { display: block; max-width: 900px !important; height: auto; margin: 0 auto; }
  .cart-success-mask { position: fixed; inset: 0; z-index: 2100; display: grid; place-items: center; background: rgba(0, 0, 0, .42); }
  .cart-success-dialog { width: min(620px, calc(100vw - 48px)); padding: 24px; border-radius: 4px; background: #fff; box-shadow: 0 18px 60px rgba(0, 0, 0, .2); }
  .success-heading { display: grid; grid-template-columns: 42px minmax(0, 1fr) 32px; gap: 12px; align-items: center; padding-bottom: 18px; border-bottom: 1px solid #eee; }
  .success-mark { display: grid; place-items: center; width: 38px; height: 38px; border-radius: 50%; color: #fff; background: #2f9e44; font-size: 22px; }
  .success-heading strong, .success-heading text { display: block; }
  .success-heading strong { font-size: 18px; }
  .success-heading text { margin-top: 4px; color: #888; font-size: 12px; }
  .success-heading button { width: 32px; height: 32px; margin: 0; padding: 0; color: #999; background: transparent; font-size: 24px; line-height: 30px; }
  .success-product { display: grid; grid-template-columns: 84px minmax(0, 1fr) auto; gap: 16px; align-items: center; min-width: 0; padding: 20px 0; }
  .success-product image { width: 84px; height: 84px; border: 1px solid #eee; }
  .success-product strong, .success-product text { display: block; overflow-wrap: anywhere; word-break: break-word; }
  .success-product strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 14px; }
  .success-product text { margin-top: 7px; color: #888; font-size: 12px; }
  .success-product .success-price { margin: 0; color: #e1251b; font-size: 18px; font-weight: 700; }
  .success-actions { display: flex; justify-content: flex-end; gap: 12px; padding-top: 16px; border-top: 1px solid #eee; }
  .success-actions button { width: 130px; height: 40px; margin: 0; border: 1px solid #ccc; border-radius: 2px; color: #555; background: #fff; line-height: 38px; font-size: 13px; }
  .success-actions .go-cart { border-color: #e1251b; color: #fff; background: #e1251b; }
}
</style>

<style lang="scss" scoped>
/* 鑷畾涔夊鑸爮 */
.custom-navbar {
  position: fixed;
  top: 0;
  left: 0;
  width: 100%;
  z-index: 999;

  .navbar-content {
    display: flex;
    align-items: center;
    justify-content: center;
    height: 44px;
    position: relative;
  }

  .nav-back {
    position: absolute;
    left: 20rpx;
    width: 64rpx;
    height: 64rpx;
    display: flex;
    align-items: center;
    justify-content: center;
    background: rgba(0, 0, 0, 0.3);
    border-radius: 50%;
    z-index: 10;

    .back-arrow {
      width: 20rpx;
      height: 20rpx;
      border-left: 4rpx solid currentColor;
      border-bottom: 4rpx solid currentColor;
      transform: rotate(45deg);
      margin-left: 6rpx;
    }
  }

  .nav-title {
    font-size: 34rpx;
    font-weight: bold;
    color: #333;
  }
}

.icon-you {
  font-size: $font-base + 2rpx;
  color: #888;
}

/* 杞挱鍥?*/
.carousel {
  height: 722rpx;
  position: relative;

  swiper {
    height: 100%;
  }

  .image-wrapper {
    width: 100%;
    height: 100%;
  }

  .swiper-item {
    display: flex;
    justify-content: center;
    align-content: center;
    height: 750rpx;
    overflow: hidden;

    image {
      width: 100%;
      height: 100%;
    }
  }
}

/* 鏍囬绠€浠?*/
.introduce-section {
  background: #fff;
  padding: 20rpx 30rpx;

  .title {
    font-size: 32rpx;
    color: $font-color-dark;
    height: 50rpx;
    line-height: 50rpx;
  }

  .title2 {
    font-size: 28rpx;
    color: $font-color-light;
    height: 46rpx;
    line-height: 46rpx;
  }

  .price-box {
    display: flex;
    align-items: baseline;
    height: 64rpx;
    padding: 10rpx 0;
    font-size: 26rpx;
    color: $uni-color-primary;
  }

  .price {
    font-size: $font-lg + 2rpx;
  }

  .m-price {
    margin: 0 12rpx;
    color: $font-color-light;
    text-decoration: line-through;
  }

  .bot-row {
    display: flex;
    align-items: center;
    height: 50rpx;
    font-size: $font-sm;
    color: $font-color-light;

    text {
      flex: 1;
    }
  }
}

/* 鍒嗕韩 */
.share-section {
  display: flex;
  align-items: center;
  color: $font-color-base;
  background: linear-gradient(to right, #fdf5f6, #fbebf6);
  padding: 12rpx 30rpx;

  .share-icon {
    display: flex;
    align-items: center;
    width: 70rpx;
    height: 30rpx;
    line-height: 1;
    border: 1rpx solid $uni-color-primary;
    border-radius: 4rpx;
    position: relative;
    overflow: hidden;
    font-size: 22rpx;
    color: $uni-color-primary;

    &:after {
      content: '';
      width: 50rpx;
      height: 50rpx;
      border-radius: 50%;
      left: -20rpx;
      top: -12rpx;
      position: absolute;
      background: $uni-color-primary;
    }
  }

  .icon-xingxing {
    position: relative;
    z-index: 1;
    font-size: 24rpx;
    margin-left: 2rpx;
    margin-right: 10rpx;
    color: #fff;
    line-height: 1;
  }

  .tit {
    font-size: $font-base;
    margin-left: 10rpx;
  }

  .icon-bangzhu1 {
    padding: 10rpx;
    font-size: 30rpx;
    line-height: 1;
  }

  .share-btn {
    flex: 1;
    text-align: right;
    font-size: $font-sm;
    color: $uni-color-primary;
  }

  .icon-you {
    font-size: $font-sm;
    margin-left: 4rpx;
    color: $uni-color-primary;
  }
}

/* 鍟嗗搧瑙勬牸鍒楄〃 */
.c-list {
  font-size: $font-sm + 2rpx;
  color: $font-color-base;
  background: #fff;

  .c-row {
    display: flex;
    align-items: center;
    padding: 20rpx 30rpx;
    position: relative;
  }

  .tit {
    width: 140rpx;
  }

  .con {
    flex: 1;
    color: $font-color-dark;

    .selected-text {
      margin-right: 10rpx;
    }
  }

  .bz-list {
    height: 40rpx;
    font-size: $font-sm + 2rpx;
    color: $font-color-dark;

    text {
      display: inline-block;
      margin-right: 30rpx;
    }
  }

  .con-list {
    flex: 1;
    display: flex;
    flex-direction: column;
    color: $font-color-dark;
    line-height: 40rpx;
  }

  .red {
    color: $uni-color-primary;
  }
}

/* 璇勪环 */
.eva-section {
  display: flex;
  flex-direction: column;
  padding: 20rpx 30rpx;
  background: #fff;
  margin-top: 16rpx;

  .e-header {
    display: flex;
    align-items: center;
    height: 70rpx;
    font-size: $font-sm + 2rpx;
    color: $font-color-light;

    .tit {
      font-size: $font-base + 2rpx;
      color: $font-color-dark;
      margin-right: 4rpx;
    }

    .tip {
      flex: 1;
      text-align: right;
    }

    .icon-you {
      margin-left: 10rpx;
    }
  }
}

.eva-box {
  display: flex;
  padding: 20rpx 0;

  .portrait {
    flex-shrink: 0;
    width: 80rpx;
    height: 80rpx;
    border-radius: 100px;
  }

  .right {
    flex: 1;
    display: flex;
    flex-direction: column;
    font-size: $font-base;
    color: $font-color-base;
    padding-left: 26rpx;

    .con {
      font-size: $font-base;
      color: $font-color-dark;
      padding: 20rpx 0;
    }

    .bot {
      display: flex;
      justify-content: space-between;
      font-size: $font-sm;
      color: $font-color-light;
    }
  }
}

/* 鍝佺墝淇℃伅 */
.brand-info {
  margin-top: 16rpx;
  background-color: #fff;
  display: flex;
  flex-direction: column;

  .brand-box {
    display: flex;
    align-items: center;
    padding: 30rpx 50rpx;

    .image-wrapper {
      width: 210rpx;
      height: 70rpx;

      image {
        width: 100%;
        height: 100%;
      }
    }

    .title {
      flex: 1;
      display: flex;
      flex-direction: column;
      font-size: $font-lg + 4rpx;
      margin-left: 30rpx;
      color: $font-color-dark;

      text:last-child {
        font-size: $font-sm;
        color: $font-color-light;
        margin-top: 8rpx;
      }
    }
  }

  .d-header {
    display: flex;
    justify-content: center;
    align-items: center;
    height: 80rpx;
    font-size: $font-base + 2rpx;
    color: $font-color-dark;
    position: relative;

    text {
      padding: 0 20rpx;
      background: #fff;
      position: relative;
      z-index: 1;
    }

    &:after {
      position: absolute;
      left: 50%;
      top: 50%;
      transform: translateX(-50%);
      width: 300rpx;
      height: 0;
      content: '';
      border-bottom: 1px solid #ccc;
    }
  }
}

/* 鍥炬枃璇︽儏 */
.detail-desc {
  background: #fff;
  margin-top: 16rpx;

  .d-header {
    display: flex;
    justify-content: center;
    align-items: center;
    height: 80rpx;
    font-size: $font-base + 2rpx;
    color: $font-color-dark;
    position: relative;

    text {
      padding: 0 20rpx;
      background: #fff;
      position: relative;
      z-index: 1;
    }

    &:after {
      position: absolute;
      left: 50%;
      top: 50%;
      transform: translateX(-50%);
      width: 300rpx;
      height: 0;
      content: '';
      border-bottom: 1px solid #ccc;
    }
  }
}

.detail-desc:deep(img) {
  width: 100%;
  height: auto;
}

/* 寮瑰嚭灞?*/
.popup {
  position: fixed;
  left: 0;
  top: 0;
  right: 0;
  bottom: 0;
  z-index: 99;

  &.show {
    display: block;

    .mask {
      animation: showPopup 0.2s linear both;
    }

    .layer {
      animation: showLayer 0.2s linear both;
    }
  }

  &.hide {
    .mask {
      animation: hidePopup 0.2s linear both;
    }

    .layer {
      animation: hideLayer 0.2s linear both;
    }
  }

  &.none {
    display: none;
  }

  .mask {
    position: fixed;
    top: 0;
    width: 100%;
    height: 100%;
    z-index: 1;
    background-color: rgba(0, 0, 0, 0.4);
  }

  .layer {
    position: fixed;
    z-index: 99;
    bottom: 0;
    width: 100%;
    min-height: 40vh;
    border-radius: 10rpx 10rpx 0 0;
    background-color: #fff;

    .btn {
      height: 66rpx;
      line-height: 66rpx;
      border-radius: 100rpx;
      background: $uni-color-primary;
      font-size: $font-base + 2rpx;
      color: #fff;
      margin: 30rpx auto 20rpx;
    }
  }

  .no-padding {
    padding: 0rpx 0rpx;
  }
}

/* 瑙勬牸閫夋嫨寮圭獥鍐呭 - 涓庢簮椤圭洰涓€鑷达紝鏀惧湪椤跺眰 */
.attr-content {
  padding: 10rpx 30rpx;

  .a-t {
    display: flex;

    image {
      width: 170rpx;
      height: 170rpx;
      flex-shrink: 0;
      margin-top: -40rpx;
      border-radius: 8rpx;
    }

    .right {
      display: flex;
      flex-direction: column;
      padding-left: 24rpx;
      font-size: $font-sm + 2rpx;
      color: $font-color-base;
      line-height: 42rpx;

      .price {
        font-size: $font-lg;
        color: $uni-color-primary;
        margin-bottom: 10rpx;
      }

      .selected-text {
        margin-right: 10rpx;
      }
    }
  }

  .attr-list {
    display: flex;
    flex-direction: column;
    font-size: $font-base + 2rpx;
    color: $font-color-base;
    padding-top: 30rpx;
    padding-left: 10rpx;
  }

  .item-list {
    padding: 20rpx 0 0;
    display: flex;
    flex-wrap: wrap;
  }
}

@keyframes showPopup {
  0% {
    opacity: 0;
  }

  100% {
    opacity: 1;
  }
}

@keyframes hidePopup {
  0% {
    opacity: 1;
  }

  100% {
    opacity: 0;
  }
}

@keyframes showLayer {
  0% {
    transform: translateY(120%);
  }

  100% {
    transform: translateY(0%);
  }
}

@keyframes hideLayer {
  0% {
    transform: translateY(0);
  }

  100% {
    transform: translateY(120%);
  }
}

/* 搴曢儴鎿嶄綔鑿滃崟 */
.page-bottom {
  position: fixed;
  left: 30rpx;
  bottom: calc(30rpx + env(safe-area-inset-bottom));
  z-index: 95;
  display: flex;
  justify-content: center;
  align-items: center;
  width: 690rpx;
  height: 100rpx;
  background: rgba(255, 255, 255, 0.9);
  box-shadow: 0 0 20rpx 0 rgba(0, 0, 0, 0.5);
  border-radius: 16rpx;

  .p-b-btn {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    font-size: $font-sm;
    color: $font-color-base;
    width: 96rpx;
    height: 80rpx;

    // navigator 缁勪欢娓叉煋涓?<a class="navigator-wrap">锛岄渶鍚屾 flex 甯冨眬
    :deep(.navigator-wrap) {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      width: 100%;
      height: 100%;
    }

    .yticon {
      font-size: 40rpx;
      line-height: 48rpx;
      color: $font-color-light;
    }

    &.active,
    &.active .yticon {
      color: $uni-color-primary;
    }

    .icon-fenxiang2 {
      font-size: 42rpx;
      transform: translateY(-2rpx);
    }

    .icon-shoucang {
      font-size: 46rpx;
    }
  }

  .action-btn-group {
    display: flex;
    height: 76rpx;
    border-radius: 100px;
    overflow: hidden;
    box-shadow: 0 20rpx 40rpx -16rpx #fa436a;
    box-shadow: 1px 2px 5px rgba(219, 63, 96, 0.4);
    background: linear-gradient(to right, #ffac30, #fa436a, #f56c6c);
    margin-left: 20rpx;
    position: relative;

    &:after {
      content: '';
      position: absolute;
      top: 50%;
      right: 50%;
      transform: translateY(-50%);
      height: 28rpx;
      width: 0;
      border-right: 1px solid rgba(255, 255, 255, 0.5);
    }

    .action-btn {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 180rpx;
      height: 100%;
      font-size: $font-base;
      padding: 0;
      border-radius: 0;
      background: transparent;
    }
  }
}

/* 浼樻儬鍒搁潰鏉?*/
.mask {
  display: flex;
  align-items: flex-end;
  position: fixed;
  left: 0;
  top: var(--window-top);
  bottom: 0;
  width: 100%;
  background: rgba(0, 0, 0, 0);
  z-index: 9995;
  transition: 0.3s;

  .mask-content {
    width: 100%;
    min-height: 30vh;
    max-height: 70vh;
    background: #f3f3f3;
    transform: translateY(100%);
    transition: 0.3s;
    overflow-y: scroll;
  }

  &.none {
    display: none;
  }

  &.show {
    background: rgba(0, 0, 0, 0.4);

    .mask-content {
      transform: translateY(0);
    }
  }
}

/* 浼樻儬鍒稿垪琛?*/
.coupon-item {
  display: flex;
  flex-direction: column;
  margin: 20rpx 24rpx;
  background: #fff;

  .con {
    display: flex;
    align-items: center;
    position: relative;
    height: 120rpx;
    padding: 0 30rpx;

    &:after {
      position: absolute;
      left: 0;
      bottom: 0;
      content: '';
      width: 100%;
      height: 0;
      border-bottom: 1px dashed #f3f3f3;
      transform: scaleY(50%);
    }
  }

  .left {
    display: flex;
    flex-direction: column;
    justify-content: center;
    flex: 1;
    overflow: hidden;
    height: 100rpx;
  }

  .title {
    font-size: 32rpx;
    color: $font-color-dark;
    margin-bottom: 10rpx;
  }

  .time {
    font-size: 24rpx;
    color: $font-color-light;
  }

  .right {
    display: flex;
    flex-direction: column;
    justify-content: center;
    align-items: center;
    font-size: 26rpx;
    color: $font-color-base;
    height: 100rpx;
  }

  .price {
    font-size: 44rpx;
    color: $base-color;

    &:before {
      content: '?';
      font-size: 34rpx;
    }
  }

  .tips {
    font-size: 24rpx;
    color: $font-color-light;
    line-height: 60rpx;
    padding-left: 30rpx;
  }

  .circle {
    position: absolute;
    left: -6rpx;
    bottom: -10rpx;
    z-index: 10;
    width: 20rpx;
    height: 20rpx;
    background: #f3f3f3;
    border-radius: 100px;

    &.r {
      left: auto;
      right: -6rpx;
    }
  }
}
</style>

<style lang="scss">
/* 闈?scoped 鏍峰紡 - 瑙勬牸閫夐」鎸夐挳鏍峰紡 */
/* 鍦?uni-app H5 绔紝scoped 鏍峰紡鏃犳硶浣滅敤浜?text 鍘熺敓缁勪欢 */
.attr-content .item-list text {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #eee;
  margin-right: 20rpx;
  margin-bottom: 20rpx;
  border-radius: 100rpx;
  min-width: 60rpx;
  height: 60rpx;
  padding: 0 20rpx;
  font-size: 28rpx;
  color: #333;
}

.attr-content .item-list text.selected {
  background: #fbebee;
  color: #e43a55;
}
</style>







