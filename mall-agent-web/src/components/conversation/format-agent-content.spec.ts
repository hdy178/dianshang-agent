import { describe, expect, it } from 'vitest'
import { formatAgentContent } from './format-agent-content'

describe('formatAgentContent', () => {
  it('extracts a markdown product table into scan-friendly rows', () => {
    const result = formatAgentContent([
      '我为你筛选了预算内的办公设备：',
      '',
      '| 商品名称 | 价格 | 库存 |',
      '| --- | --- | --- |',
      '| Logitech K400 无线键盘 | ¥158.04 | ✅ 有货 |',
      '| Patriot P210 512GB SSD | ¥179.93 | ✅ 有货 |',
      '',
      '建议优先选择键盘套装。',
    ].join('\n'))

    expect(result.intro).toEqual(['我为你筛选了预算内的办公设备：'])
    expect(result.table).toEqual([
      { name: 'Logitech K400 无线键盘', price: '¥158.04', stock: '✅ 有货', detail: '' },
      { name: 'Patriot P210 512GB SSD', price: '¥179.93', stock: '✅ 有货', detail: '' },
    ])
    expect(result.outro).toEqual(['建议优先选择键盘套装。'])
  })

  it('keeps ordinary assistant text as paragraphs', () => {
    expect(formatAgentContent('先告诉我你的预算和使用场景。').table).toEqual([])
    expect(formatAgentContent('先告诉我你的预算和使用场景。').intro).toEqual(['先告诉我你的预算和使用场景。'])
  })

  it('ignores malformed rows without throwing', () => {
    const result = formatAgentContent([
      '| 商品名称 | 价格 | 库存 |',
      '| --- | --- | --- |',
      '| | | |',
      '| 只有名称 | | |',
    ].join('\n'))

    expect(result.table).toEqual([])
    expect(result.intro).toContain('| 只有名称 | | |')
  })
})
