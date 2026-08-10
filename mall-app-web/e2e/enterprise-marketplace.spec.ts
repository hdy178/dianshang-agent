import { expect, test, type Page } from '@playwright/test'

const demoCredential = process.env.E2E_DEMO_PASSWORD
const consoleErrors = new WeakMap<Page, string[]>()

function uniInput(page: Page, placeholder: string) {
  return page.locator('uni-input').filter({ hasText: placeholder }).locator('input')
}

test.beforeEach(async ({ page }) => {
  const errors: string[] = []
  consoleErrors.set(page, errors)
  page.on('console', message => {
    if (message.type() === 'error') errors.push(`console: ${message.text()}`)
  })
  page.on('pageerror', error => errors.push(`page: ${error.message}`))
})

test.afterEach(async ({ page }) => {
  expect(consoleErrors.get(page) ?? []).toEqual([])
})

async function login(page: Page, username: string) {
  if (!demoCredential) throw new Error('E2E_DEMO_PASSWORD is required for authenticated E2E tests')
  await page.goto('/#/pages/public/login')
  await uniInput(page, '请输入用户名').fill(username)
  await uniInput(page, '8-18位不含特殊字符的数字、字母组合').fill(demoCredential)
  const response = page.waitForResponse(item => item.url().includes('/sso/login'))
  await page.locator('.container .confirm-btn').click()
  expect((await response).status()).toBe(200)
  await expect(page).toHaveURL(/#\/$/)
  await expect.poll(() => page.evaluate(() => ({
    token: Boolean(localStorage.getItem('token')),
    password: localStorage.getItem('password'),
  }))).toEqual({ token: true, password: null })
}

async function assertImagesContainPixels(page: Page, selector: string, minimum: number) {
  const images = page.locator(selector)
  await expect.poll(() => images.count()).toBeGreaterThanOrEqual(minimum)
  await expect.poll(async () => images.evaluateAll(nodes => nodes.every(node => {
    const image = node as HTMLImageElement
    return image.complete && image.naturalWidth > 20 && image.naturalHeight > 20
  }))).toBe(true)

  const diversity = await images.evaluateAll(nodes => nodes.slice(0, 6).map(node => {
    const image = node as HTMLImageElement
    const canvas = document.createElement('canvas')
    canvas.width = 12
    canvas.height = 12
    const context = canvas.getContext('2d', { willReadFrequently: true })
    if (!context) return 0
    context.drawImage(image, 0, 0, 12, 12)
    const data = context.getImageData(0, 0, 12, 12).data
    const colors = new Set<string>()
    for (let index = 0; index < data.length; index += 16) {
      colors.add(`${data[index]}:${data[index + 1]}:${data[index + 2]}:${data[index + 3]}`)
    }
    return colors.size
  }))
  expect(diversity.every(value => value > 3)).toBe(true)
}

test('desktop home renders a stable catalog with real image pixels', async ({ page }) => {
  await page.goto('/')
  await expect(page).toHaveTitle(/Mall商城/)
  await expect(page.getByText('精选好物', { exact: true }).first()).toBeVisible()
  await expect(page.locator('.product-card')).toHaveCount(18)
  await assertImagesContainPixels(page, '.product-card img', 18)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBe(true)
  await page.screenshot({ path: 'test-results/desktop-home.png', fullPage: true })
})

test('search results navigate to a desktop product detail without broken images', async ({ page }) => {
  await page.goto('/#/pages/product/list?keyword=%E7%94%B5%E8%84%91')
  await expect(page.locator('.desktop-breadcrumb')).toContainText('电脑')
  await expect.poll(() => page.locator('.goods-item').count()).toBeGreaterThan(0)
  await assertImagesContainPixels(page, '.goods-item img', 1)
  await page.locator('.goods-item').first().click()
  await expect(page).toHaveURL(/pages\/product\/product\?id=/)
  await expect(page.locator('.introduce-section')).toBeVisible()
  await assertImagesContainPixels(page, '.carousel img', 1)
})

test('registration code, registration and login complete without storing a password', async ({ page }) => {
  const suffix = String(Date.now())
  const username = `e2e_${suffix.slice(-10)}`
  const telephone = `139${suffix.slice(-8)}`
  const credential = 'E2eTest12345'

  await page.goto('/#/pages/public/register?mode=register')
  await uniInput(page, '请输入用户名').fill(username)
  await uniInput(page, '请输入手机号').fill(telephone)
  await uniInput(page, '8-18位不含特殊字符的数字、字母组合').fill(credential)
  const codeResponse = page.waitForResponse(item => item.url().includes('/sso/getAuthCode'))
  await page.locator('.get-code-btn').click()
  const codePayload = await (await codeResponse).json() as { code: number; data: string }
  expect(codePayload.code).toBe(200)
  expect(codePayload.data).toMatch(/^\d{6}$/)
  await uniInput(page, '请输入验证码').fill(codePayload.data)
  const registerResponse = page.waitForResponse(item => item.url().includes('/sso/register'))
  await page.locator('.container .confirm-btn').click()
  expect((await registerResponse).status()).toBe(200)
  await expect(page).toHaveURL(/pages\/public\/login/)

  await uniInput(page, '请输入用户名').fill(username)
  await uniInput(page, '8-18位不含特殊字符的数字、字母组合').fill(credential)
  await page.locator('.container .confirm-btn').click()
  await expect(page).toHaveURL(/#\/$/)
  expect(await page.evaluate(() => localStorage.getItem('password'))).toBeNull()
})

test('merchant owner sees only the owned shop catalog, orders and statements', async ({ page }) => {
  test.skip(!demoCredential, 'Set E2E_DEMO_PASSWORD to run authenticated workflows')
  await login(page, 'aurora_owner')
  await page.goto('/#/pages/merchant/index')
  await expect(page.getByText('店铺经营中心')).toBeVisible()
  await expect(page.locator('.shop-picker')).toContainText('极光数码旗舰店')
  await expect.poll(() => page.locator('.product-table .table-row').count()).toBeGreaterThan(0)
  await assertImagesContainPixels(page, '.product-table img', 1)
  await page.locator('.workspace-nav uni-button').filter({ hasText: '订单履约' }).click()
  await expect(page.locator('.section-heading')).toContainText('订单履约')
  await page.locator('.workspace-nav uni-button').filter({ hasText: '财务结算' }).click()
  await expect(page.locator('.section-heading')).toContainText('财务结算')
})

test('shop customer-service console is routed to the operator shop', async ({ page }) => {
  test.skip(!demoCredential, 'Set E2E_DEMO_PASSWORD to run authenticated workflows')
  await login(page, 'aurora_cs_1')
  await page.goto('/#/pages/service/conversation?shopId=920001')
  await expect(page.getByText('客服接待工作台')).toBeVisible()
  await expect(page.getByTestId('assigned-shop').first()).toHaveText('极光数码旗舰店')
  await expect(page.getByText('店铺隔离已启用')).toBeVisible()
})

test('embedded Agent reuses the storefront JWT and returns product cards with images', async ({ page }) => {
  test.skip(!demoCredential, 'Set E2E_DEMO_PASSWORD to run authenticated workflows')
  await login(page, 'enterprise_buyer')
  await page.goto('/')
  await page.getByTestId('agent-launcher').click()
  const agent = page.frameLocator('iframe[title="Mall AI 智能导购"]')
  await expect(agent.getByText(/PROD · /)).toBeVisible()
  await expect(agent.locator('input[name="password"]')).toHaveCount(0)
  await agent.getByLabel('向智能导购发送消息').fill('请推荐8000元以内适合办公的电脑，必须展示商品图片并说明理由')
  await agent.getByTestId('send-message').click()
  await expect(agent.getByTestId('product-card').first()).toBeVisible({ timeout: 120_000 })
  await expect.poll(() => agent.getByTestId('product-card').count()).toBeGreaterThan(0)
  await expect(agent.locator('[data-testid="product-card"] img').first()).toBeVisible()
  expect(await agent.locator('[data-testid="product-card"] img').first().evaluate(node => {
    const image = node as HTMLImageElement
    return image.complete && image.naturalWidth > 20 && image.naturalHeight > 20
  })).toBe(true)
})
