import { expect, test } from '@playwright/test'
import { installAgentRoutes } from './fixtures/agent-routes'

test('captures the approved portfolio workbench state', async ({ page }) => {
  test.skip(process.env.CAPTURE_AGENT_SCREENSHOT !== '1', 'Screenshot capture is opt-in')
  await page.setViewportSize({ width: 1440, height: 900 })
  await installAgentRoutes(page, 'portfolio')
  await page.goto('/')
  await page.getByRole('textbox', { name: '消息' }).fill('预算 7000，推荐 Java AI 开发本')
  await page.getByRole('textbox', { name: '消息' }).press('Enter')
  await expect(page.getByText('ThinkBook 性价比更高')).toBeVisible()
  await expect(page.getByText('需要你的明确确认')).toBeVisible()
  await expect(page.getByText('searchProducts')).toBeVisible()
  await expect(page.getByText('LOCAL MOCK')).toBeVisible()
  await page.evaluate(() => { document.body.style.zoom = '0.8' })
  await page.locator('.message-scroll').evaluate((element) => {
    element.scrollTop = element.scrollHeight
  })
  await expect(page.getByRole('table', { name: '商品关键参数对比' })).toBeVisible()
  await page.screenshot({
    path: '../docs/agent/images/workbench.png',
    animations: 'disabled',
    caret: 'hide',
  })
})
