import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import type { ProductComparison as ProductComparisonDto } from '../../api/agent-types'
import ProductComparison from './ProductComparison.vue'

const comparison: ProductComparisonDto = {
  schemaVersion: 'v1',
  products: [
    { productId: 2, name: '第二列', price: null, inStock: false },
    { productId: 1, name: '第一列', price: 0, inStock: true },
    { productId: 3, name: '缺失商品', price: 88, inStock: true },
  ],
  dimensions: ['续航', '独显', '重量', '无配对项'],
  rows: [
    { dimension: '续航', values: [{ productId: 1, value: 0 }, { productId: 2, value: '8 小时' }] },
    { dimension: '独显', values: [{ productId: 2, value: false }, { productId: 1, value: true }] },
    { dimension: '重量', values: [{ productId: 3, value: '1.4kg' }, { productId: 1, value: '1.5kg' }] },
    { dimension: '无配对项', values: [{ productId: 1, value: '存在' }] },
  ],
  missingProductIds: [3],
  observedAt: '2026-08-09T01:02:03Z',
  summary: '后端观测摘要',
}

describe('ProductComparison', () => {
  it('maps the real value array in product order and preserves zero and false', () => {
    const wrapper = mount(ProductComparison, { props: { comparison } })
    const headers = wrapper.findAll('thead th').map(cell => cell.text())
    expect(headers).toEqual(['对比维度', '第二列', '第一列', '缺失商品'])

    const rows = wrapper.findAll('tbody tr').map(row => row.findAll('th,td').map(cell => cell.text()))
    expect(rows).toContainEqual(['价格', '暂无数据', '￥0.00', '暂无数据'])
    expect(rows).toContainEqual(['续航', '8 小时', '0', '暂无数据'])
    expect(rows).toContainEqual(['独显', '否', '是', '暂无数据'])
    expect(rows).toContainEqual(['无配对项', '暂无数据', '存在', '暂无数据'])
    expect(wrapper.text()).not.toContain('0 小时')
  })

  it('uses semantic, accessible and narrow-screen-safe table markup', () => {
    const wrapper = mount(ProductComparison, { props: { comparison } })
    expect(wrapper.get('table').attributes('aria-describedby')).toBe('comparison-meta')
    expect(wrapper.get('caption').text()).toBe('商品关键参数对比')
    expect(wrapper.get('.comparison-scroll').attributes('tabindex')).toBe('0')
    expect(wrapper.get('.comparison-scroll').attributes('aria-label')).toBe('商品对比表，可横向滚动')
    expect(wrapper.findAll('thead th[scope="col"]')).toHaveLength(4)
    expect(wrapper.findAll('tbody th[scope="row"]')).toHaveLength(5)
    expect(wrapper.get('#comparison-meta').text()).toContain('后端观测摘要')
    expect(wrapper.get('#comparison-meta').text()).toContain('2026-08-09 09:02:03 (Asia/Shanghai)')
  })
})
