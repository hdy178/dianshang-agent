<script setup lang="ts">
import type { ProductComparison } from '../../api/agent-types'

const props = defineProps<{ comparison: ProductComparison }>()
const cny = new Intl.NumberFormat('zh-CN', {
  style: 'currency', currency: 'CNY', minimumFractionDigits: 2, maximumFractionDigits: 2,
})

function unavailable(productId: number) {
  return props.comparison.missingProductIds.includes(productId)
}

function formatPrice(product: ProductComparison['products'][number]) {
  return unavailable(product.productId) || product.price == null ? '暂无数据' : cny.format(product.price)
}

function formatValue(row: ProductComparison['rows'][number], productId: number) {
  if (unavailable(productId)) return '暂无数据'
  const pair = row.values.find(item => item.productId === productId)
  if (!pair) return '暂无数据'
  if (typeof pair.value === 'boolean') return pair.value ? '是' : '否'
  return String(pair.value)
}

function formatObservedAt(value: string) {
  const date = new Date(value)
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  }).formatToParts(date)
  const byType = Object.fromEntries(parts.map(part => [part.type, part.value]))
  return `${byType.year}-${byType.month}-${byType.day} ${byType.hour}:${byType.minute}:${byType.second} (Asia/Shanghai)`
}
</script>

<template>
  <section class="product-comparison" aria-labelledby="comparison-title">
    <div class="artifact-heading">
      <div><span class="eyebrow">结构化对比 · v1</span><h3 id="comparison-title">商品对比</h3></div>
    </div>
    <div class="comparison-scroll" tabindex="0" aria-label="商品对比表，可横向滚动">
      <table aria-describedby="comparison-meta">
        <caption>商品关键参数对比</caption>
        <thead><tr><th scope="col">对比维度</th><th v-for="product in comparison.products" :key="product.productId" scope="col">{{ product.name }}</th></tr></thead>
        <tbody>
          <tr><th scope="row">价格</th><td v-for="product in comparison.products" :key="product.productId">{{ formatPrice(product) }}</td></tr>
          <tr v-for="row in comparison.rows" :key="row.dimension">
            <th scope="row">{{ row.dimension }}</th>
            <td v-for="product in comparison.products" :key="product.productId">{{ formatValue(row, product.productId) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p id="comparison-meta" class="comparison-meta">
      <strong>{{ comparison.summary }}</strong><span>观测时间：{{ formatObservedAt(comparison.observedAt) }}</span>
    </p>
  </section>
</template>
