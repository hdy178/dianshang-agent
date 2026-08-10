<script setup lang="ts">
import { Picture } from '@element-plus/icons-vue'
import { reactive } from 'vue'
import type { ProductCard } from '../../api/agent-types'
import { resolveAssetUrl } from '../../utils/asset-url'

defineProps<{ products: ProductCard[] }>()

const failedImages = reactive(new Set<number>())
const cny = new Intl.NumberFormat('zh-CN', {
  style: 'currency', currency: 'CNY', minimumFractionDigits: 2, maximumFractionDigits: 2,
})

function formatPrice(price: number | null | undefined) {
  return price == null ? '暂无数据' : cny.format(price)
}

function stockLabel(product: ProductCard) {
  if (product.inStock === false) return '暂时无货'
  if (product.inStock !== true) return '库存状态未知'
  return product.stock == null ? '有货' : `有货 · 库存 ${product.stock}`
}

function imageUrl(product: ProductCard) {
  return resolveAssetUrl(product.imageUrl)
}
</script>

<template>
  <section class="product-artifact" aria-labelledby="product-artifact-title">
    <div class="artifact-heading">
      <div><span class="eyebrow">实时商品数据</span><h3 id="product-artifact-title">商品候选</h3></div>
      <small>{{ products.length }} 项</small>
    </div>
    <div class="product-card-grid product-card-grid-responsive">
      <article v-for="product in products" :key="product.productId" class="product-card" data-testid="product-card">
        <div class="product-image-frame">
          <img
            v-if="imageUrl(product) && !failedImages.has(product.productId)"
            :src="imageUrl(product) ?? undefined" :alt="`${product.name} 商品图片`"
            loading="lazy" referrerpolicy="no-referrer"
            @error="failedImages.add(product.productId)"
          >
          <div v-else class="product-image-fallback" data-testid="image-fallback" aria-label="商品图片暂无数据">
            <Picture aria-hidden="true" /><span>图片暂无数据</span>
          </div>
        </div>
        <div class="product-card-body">
          <small class="product-id">商品 #{{ product.productId }}<template v-if="product.skuId"> · SKU {{ product.skuId }}</template></small>
          <h4>{{ product.name }}</h4>
          <p v-if="product.subtitle" class="product-subtitle">{{ product.subtitle }}</p>
          <p class="product-price">{{ formatPrice(product.price) }}</p>
          <span class="stock-status" :class="{ available: product.inStock === true, unavailable: product.inStock === false }">
            {{ stockLabel(product) }}
          </span>
        </div>
      </article>
    </div>
  </section>
</template>
