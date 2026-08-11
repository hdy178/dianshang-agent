import { expect, test, type Page } from '@playwright/test'
import { installAgentRoutes, type AgentRouteFixture, type AgentRouteScenario } from './fixtures/agent-routes'

async function sendRequest(page: Page, scenario: AgentRouteScenario = 'main'): Promise<AgentRouteFixture> {
  const fixture = await installAgentRoutes(page, scenario)
  await page.goto('/')
  await expect(page.getByText('LOCAL MOCK')).toBeVisible()
  await page.getByRole('textbox', { name: '消息' }).fill('预算 7000，推荐 Java AI 开发本')
  await page.getByRole('textbox', { name: '消息' }).press('Enter')
  return fixture
}

test('completes an auditable recommendation and one explicit cart confirmation', async ({ page }) => {
  const fixture = await sendRequest(page)
  await expect(page.getByText('ThinkBook 14+ &lt;img src=x onerror=alert(1)&gt;')).toBeVisible()
  await expect(page.getByText('ThinkBook 性价比更高')).toBeVisible()
  await expect(page.getByText('searchProducts')).toBeVisible()
  await expect(page.getByText('128 ms')).toBeVisible()
  await expect(page.getByText('<script>window.__xss = true</script>')).toBeVisible()
  await expect(page.locator('script').filter({ hasText: 'window.__xss' })).toHaveCount(0)
  await expect(page.locator('img')).toHaveCount(0)
  await expect(page.getByText('需要你的明确确认')).toBeVisible()
  await expect(page.getByText('最终价格由商城权威服务计算；当前动作不含价格字段。')).toBeVisible()
  expect(fixture.actionCalls('confirm')).toHaveLength(0)

  await page.getByTestId('confirm-cart').click()
  await expect(page.getByText('已加入购物车')).toBeVisible()
  await expect(page.getByTestId('action-state')).toHaveText('已完成')
  await expect(page.getByText('需要你的明确确认')).toHaveCount(0)
  await expect(page.getByText('PENDING')).toHaveCount(0)
  await expect(page.getByText('购物车条目：88')).toBeVisible()
  expect(fixture.actionCalls('confirm')).toHaveLength(1)
  expect(JSON.parse(fixture.requests.find(request => request.pathname === '/agent/conversations' && request.method === 'POST')?.body ?? '{}'))
    .toEqual({ title: '预算 7000，推荐 Java AI 开发本' })
  fixture.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/confirm',
  ])
  fixture.assertSafeRequests()
})

test('maps a replayed receipt without duplicating cart state', async ({ page }) => {
  const fixture = await sendRequest(page, 'replayed')
  await page.getByTestId('confirm-cart').click()
  await expect(page.getByText('该操作已完成')).toBeVisible()
  await expect(page.getByText(/购物车条目/)).toHaveCount(0)
  expect(fixture.actionCalls('confirm')).toHaveLength(1)
  fixture.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/confirm',
  ])
  fixture.assertSafeRequests()
})

test('supports explicit cancel, expired lock and retryable rate limiting', async ({ page }) => {
  const cancelled = await sendRequest(page, 'cancel')
  await page.getByTestId('cancel-cart').click()
  await expect(page.getByText('操作已取消')).toBeVisible()
  await expect(page.getByTestId('action-state')).toHaveText('已取消')
  expect(cancelled.actionCalls('cancel')).toHaveLength(1)
  expect(cancelled.actionCalls('confirm')).toHaveLength(0)
  cancelled.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/cancel',
  ])
  cancelled.assertSafeRequests()

  await page.unrouteAll({ behavior: 'wait' })
  const expired = await sendRequest(page, 'expired')
  await expect(page.getByText('确认已过期，请重新发起请求')).toBeVisible()
  await expect(page.getByTestId('action-state')).toHaveText('已过期')
  await expect(page.getByTestId('confirm-cart')).toHaveCount(0)
  expect(expired.actionCalls('confirm')).toHaveLength(0)
  expired.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages',
  ])

  await page.unrouteAll({ behavior: 'wait' })
  const limited = await sendRequest(page, 'rate-limited')
  await page.getByTestId('confirm-cart').click()
  await expect(page.getByRole('alert').filter({ hasText: '操作过于频繁，请稍后重试' })).toBeVisible()
  await expect(page.getByText('追踪编号：trace-rate-001')).toBeVisible()
  await expect(page.getByText('raw internal limit details')).toHaveCount(0)
  await expect(page.getByTestId('confirm-cart')).toBeEnabled()
  limited.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/confirm',
  ])
  limited.assertSafeRequests()
})

test('manually replays one suffix after interruption without duplicate content', async ({ page }) => {
  const fixture = await sendRequest(page, 'disconnect')
  await expect(page.getByText('本次生成已停止，已保留现有内容。')).toBeVisible()
  await expect(page.getByText('已保留的前半段')).toBeVisible()
  await page.getByTestId('recover-response').click()
  await expect(page.getByText('已保留的前半段，恢复完成')).toBeVisible()
  await expect(page.getByText('重复内容')).toHaveCount(0)

  const replay = fixture.requests.find(request => request.pathname.endsWith('/messages/9/events'))
  expect(replay?.method).toBe('GET')
  expect(replay?.headers['last-event-id']).toBe('1')
  expect(replay?.body).toBeNull()
  await expect(page.getByTestId('recover-response')).toHaveCount(0)
  fixture.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'GET /agent/conversations/7/messages/9/events',
  ])
  fixture.assertSafeRequests()
})

test('keeps confirmation keyboard-operable inside mobile and tablet audit drawers', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const mobile = await sendRequest(page)
  await page.getByTestId('toggle-trace').click()
  const drawer = page.locator('.insight-rail')
  await expect(drawer).toHaveAttribute('role', 'dialog')
  await page.getByTestId('confirm-cart').focus()
  await page.keyboard.press('Enter')
  await expect(page.getByText('已加入购物车')).toBeVisible()
  expect(mobile.actionCalls('confirm')).toHaveLength(1)
  mobile.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/confirm',
  ])

  await page.unrouteAll({ behavior: 'wait' })
  await page.setViewportSize({ width: 1100, height: 800 })
  const tablet = await sendRequest(page, 'cancel')
  await page.getByTestId('toggle-trace').click()
  await expect(page.locator('.insight-rail')).toHaveAttribute('aria-modal', 'true')
  await page.getByTestId('cancel-cart').focus()
  await page.keyboard.press('Enter')
  await expect(page.getByText('操作已取消')).toBeVisible()
  expect(tablet.actionCalls('cancel')).toHaveLength(1)
  tablet.assertRequestSequence([
    'GET /agent/conversations', 'POST /agent/conversations', 'GET /agent/conversations/7',
    'GET /agent/actions/pending', 'GET /enterprise/agent/actions/pending',
    'POST /agent/conversations/7/messages', 'POST /agent/actions/5/cancel',
  ])
  tablet.assertSafeRequests()
})
