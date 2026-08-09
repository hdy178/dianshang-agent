import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import ProductCardGrid from './ProductCardGrid.vue'

describe('ProductCardGrid', () => {
  it('renders complete and nullable product data without inventing values', async () => {
    const wrapper = mount(ProductCardGrid, {
      props: {
        products: [
          { productId: 1, skuId: 11, name: 'ThinkBook 14+', subtitle: '高性能办公本', imageUrl: 'https://img.example.test/1.jpg', price: 0, stock: 8, inStock: true },
          { productId: 2, name: '信息不足商品', subtitle: null, imageUrl: null, price: null, stock: null, inStock: null },
          { productId: 3, name: '暂时缺货商品', imageUrl: '/images/3.jpg', price: 6999, stock: 0, inStock: false },
        ],
      },
    })

    expect(wrapper.text()).toContain('¥0.00')
    expect(wrapper.text()).toContain('SKU 11')
    expect(wrapper.text()).toContain('有货 · 库存 8')
    expect(wrapper.text()).toContain('库存状态未知')
    expect(wrapper.text()).toContain('暂时无货')
    expect(wrapper.text()).toContain('暂无数据')
    expect(wrapper.findAll('[data-testid="product-card"]')).toHaveLength(3)
    expect(wrapper.get('.product-card-grid').classes()).toContain('product-card-grid-responsive')

    const image = wrapper.get('img')
    expect(image.attributes()).toMatchObject({
      src: 'https://img.example.test/1.jpg',
      alt: 'ThinkBook 14+ 商品图片',
      loading: 'lazy',
      referrerpolicy: 'no-referrer',
    })
    await image.trigger('error')
    expect(wrapper.findAll('img')).toHaveLength(1)
    expect(wrapper.get('img').attributes('src')).toBe('/images/3.jpg')
    expect(wrapper.findAll('[data-testid="image-fallback"]').length).toBeGreaterThan(1)
  })

  it('keeps hostile names and subtitles as text-only content', () => {
    const wrapper = mount(ProductCardGrid, {
      props: { products: [{ productId: 9, name: '<img src=x onerror=alert(1)>', subtitle: '<script>steal()</script>' }] },
    })
    expect(wrapper.text()).toContain('<img src=x onerror=alert(1)>')
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.get('h4').html()).toContain('&lt;img src=x onerror=alert(1)&gt;')
  })
})
