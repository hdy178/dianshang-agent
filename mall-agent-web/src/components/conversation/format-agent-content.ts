export interface AgentProductRow {
  name: string
  price: string
  stock: string
  detail: string
}

export interface FormattedAgentContent {
  intro: string[]
  table: AgentProductRow[]
  outro: string[]
}

const tableHeaderPattern = /商品|产品|名称/i

function cleanLine(line: string) {
  return line
    .replace(/^\s{0,3}(?:#{1,6}|[-*])\s*/u, '')
    .replace(/\s+/gu, ' ')
    .trim()
}

function cellsFrom(line: string) {
  const normalized = line.trim().replace(/^\|/u, '').replace(/\|$/u, '')
  return normalized.split('|').map(cell => cell.trim())
}

function isDivider(line: string) {
  return cellsFrom(line).every(cell => /^:?-{2,}:?$/u.test(cell))
}

function isTableRow(line: string) {
  return line.includes('|') && cellsFrom(line).length >= 2
}

function compactParagraphs(lines: string[]) {
  return lines.map(cleanLine).filter(Boolean)
}

export function formatAgentContent(content: string): FormattedAgentContent {
  const lines = content.replace(/\r\n?/gu, '\n').split('\n')
  const headerIndex = lines.findIndex(line => {
    if (!isTableRow(line) || isDivider(line)) return false
    return cellsFrom(line).some(cell => tableHeaderPattern.test(cell))
  })

  if (headerIndex < 0) {
    return { intro: compactParagraphs(lines), table: [], outro: [] }
  }

  const headers = cellsFrom(lines[headerIndex] ?? '').map(cell => cell.toLowerCase())
  const nameIndex = Math.max(0, headers.findIndex(cell => /商品|产品|名称/u.test(cell)))
  const priceIndex = headers.findIndex(cell => /价格|售价|金额/u.test(cell))
  const stockIndex = headers.findIndex(cell => /库存|状态|现货/u.test(cell))
  const table: AgentProductRow[] = []
  let tableEnd = headerIndex + 1

  for (; tableEnd < lines.length; tableEnd += 1) {
    const line = lines[tableEnd] ?? ''
    if (!line.trim()) continue
    if (!isTableRow(line)) break
    if (isDivider(line)) continue

    const cells = cellsFrom(line)
    const name = cells[nameIndex] ?? ''
    const price = priceIndex >= 0 ? (cells[priceIndex] ?? '') : ''
    const stock = stockIndex >= 0 ? (cells[stockIndex] ?? '') : ''
    const detail = cells
      .filter((_, index) => index !== nameIndex && index !== priceIndex && index !== stockIndex)
      .filter(Boolean)
      .join(' / ')

    if (name && (price || stock || detail)) table.push({ name, price, stock, detail })
  }

  if (!table.length) {
    return { intro: compactParagraphs(lines), table: [], outro: [] }
  }

  return {
    intro: compactParagraphs(lines.slice(0, headerIndex)),
    table,
    outro: compactParagraphs(lines.slice(tableEnd)),
  }
}
