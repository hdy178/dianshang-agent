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

async function loginWithMockMember(page: Page) {
  await page.route('**/sso/login', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { token: 'mock-member-token', tokenHead: 'Bearer ' },
  } }))
  await page.route('**/sso/info', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { id: 80001, username: 'purchase_e2e', nickname: 'Purchase E2E' },
  } }))
  await page.goto('/#/pages/public/login')
  await uniInput(page, '请输入用户名').fill('purchase_e2e')
  await uniInput(page, '8-18位不含特殊字符的数字、字母组合').fill('MockPassword123')
  const loginResponse = page.waitForResponse(item => item.url().includes('/sso/login'))
  const memberResponse = page.waitForResponse(item => item.url().includes('/sso/info'))
  await page.locator('.container .confirm-btn').click()
  expect((await loginResponse).status()).toBe(200)
  expect((await memberResponse).status()).toBe(200)
  await expect(page).toHaveURL(/#\/$/)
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

async function assertDesktopRoute(page: Page, route: string, marker: string) {
  await page.goto(route)
  await expect(page.locator(marker).first()).toBeVisible()
  await page.waitForLoadState('networkidle')
  await expect(page.locator('.desktop-shell')).toBeVisible()
  expect(await page.locator('uni-tabbar').isVisible().catch(() => false)).toBe(false)
  expect(await page.locator('uni-page-head').isVisible().catch(() => false)).toBe(false)
  expect(await page.evaluate(() => {
    const visibleBanners = [...document.querySelectorAll<HTMLElement>('.banner-image, .discovery-banner')]
      .filter(node => node.offsetParent !== null)
    return document.documentElement.scrollWidth <= window.innerWidth + 1
      && visibleBanners.every(node => node.getBoundingClientRect().height <= 240)
  })).toBe(true)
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

test('embedded Agent loads only after the shopper opens it', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByTestId('agent-launcher')).toBeVisible()
  await expect(page.locator('iframe[title="Mall AI 智能导购"]')).toHaveCount(0)

  await page.getByTestId('agent-launcher').click()
  await expect(page.locator('iframe[title="Mall AI 智能导购"]')).toHaveCount(1)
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

test('new, hot and brand discovery routes use bounded desktop catalogs', async ({ page }) => {
  const routes = [
    ['/#/pages/product/newProductList', '.discovery-product-card'],
    ['/#/pages/product/hotProductList', '.discovery-product-card'],
    ['/#/pages/brand/list', '.discovery-brand-card'],
  ] as const

  for (const [route, cardSelector] of routes) {
    await page.goto(route)
    await expect(page.locator('.desktop-discovery-page')).toBeVisible()
    await expect.poll(() => page.locator(cardSelector).count()).toBeGreaterThan(0)
    await assertImagesContainPixels(page, '.discovery-banner img', 1)
    await assertImagesContainPixels(page, cardSelector === '.discovery-brand-card' ? '.discovery-brand-card img' : '.discovery-product-card img', 1)
    const banner = await page.locator('.discovery-banner').boundingBox()
    expect(banner?.height).toBeLessThanOrEqual(240)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBe(true)
  }
})

test('all public catalog and account entry routes use the desktop shell', async ({ page }) => {
  const routes = [
    ['/#/pages/category/category', '.left-aside'],
    ['/#/pages/product/search', '.search-bar'],
    ['/#/pages/product/list?keyword=%E7%94%B5%E8%84%91', '.catalog-layout'],
    ['/#/pages/product/product?id=1001', '.introduce-section'],
    ['/#/pages/product/newProductList', '.discovery-product-grid'],
    ['/#/pages/product/hotProductList', '.discovery-product-grid'],
    ['/#/pages/brand/list', '.discovery-brand-grid'],
    ['/#/pages/notice/notice', '.notice-item'],
    ['/#/pages/set/set', '.container'],
  ] as const

  for (const [route, marker] of routes) await assertDesktopRoute(page, route, marker)
})

test('authenticated buyer routes remain desktop-sized across account workflows', async ({ page }) => {
  test.skip(!demoCredential, 'Set E2E_DEMO_PASSWORD to run authenticated workflows')
  await login(page, 'enterprise_buyer')
  const routes = [
    ['/#/pages/cart/cart', '.container'],
    ['/#/pages/user/user', '.container'],
    ['/#/pages/order/order', '.content'],
    ['/#/pages/address/address', '.content'],
    ['/#/pages/address/addressManage', '.content'],
    ['/#/pages/coupon/couponList', '.content'],
    ['/#/pages/user/readHistory', '.content'],
    ['/#/pages/user/productCollection', '.content'],
    ['/#/pages/user/brandAttention', '.content'],
  ] as const

  for (const [route, marker] of routes) await assertDesktopRoute(page, route, marker)
})

test('product purchase controls submit the selected quantity and update cart feedback', async ({ page }) => {
  let submittedQuantity = 0
  let cartQuantity = 0
  await page.route('**/cart/list', async route => {
    await route.fulfill({ json: {
      code: 200, message: 'success', data: cartQuantity === 0 ? [] : [{ id: '90001', quantity: cartQuantity }],
    } })
  })
  await page.route('**/cart/add', async route => {
    submittedQuantity = Number((route.request().postDataJSON() as { quantity?: number }).quantity ?? 0)
    cartQuantity = submittedQuantity
    await route.fulfill({ json: { code: 200, message: 'success', data: 1 } })
  })
  await page.route('**/member/readHistory/create', route => route.fulfill({ json: {
    code: 200, message: 'success', data: 1,
  } }))
  await page.route('**/member/productCollection/detail**', route => route.fulfill({ json: {
    code: 200, message: 'success', data: null,
  } }))
  await loginWithMockMember(page)

  await page.goto('/#/pages/product/product?id=910000')
  await expect(page.getByTestId('purchase-quantity')).toHaveText('1')
  await page.getByTestId('quantity-increase').click()
  await expect(page.getByTestId('purchase-quantity')).toHaveText('2')
  await page.getByTestId('add-to-cart').click()

  await expect(page.getByTestId('cart-success')).toBeVisible()
  await expect(page.getByTestId('cart-success')).toContainText('已成功加入购物车')
  await expect(page.getByTestId('cart-success')).toContainText('数量 2')
  expect(submittedQuantity).toBe(2)
  await expect(page.getByTestId('desktop-cart-count')).toHaveText('2')
  await page.getByTestId('continue-shopping').click()
  await expect(page.getByTestId('cart-success')).toHaveCount(0)
})

test('checkout failure never renders NaN or permits an empty order submission', async ({ page }) => {
  await page.route('**/cart/list', route => route.fulfill({ json: {
    code: 200, message: 'success', data: [{ id: '141', quantity: 1 }],
  } }))
  await page.route('**/order/generateConfirmOrder', route => route.fulfill({ json: {
    code: 500, message: '购物车中有已失效商品，请返回购物车删除后重试', data: null,
  } }))
  await loginWithMockMember(page)

  await page.goto('/#/pages/order/createOrder?cartIds=%5B141%5D')
  await expect(page.getByTestId('checkout-error')).toContainText('购物车中有已失效商品')
  await expect(page.getByTestId('submit-order')).toBeDisabled()
  expect(await page.locator('body').innerText()).not.toContain('NaN')
})

test('checkout success renders a finite desktop confirmation ready to submit', async ({ page }) => {
  await page.route('**/cart/list', route => route.fulfill({ json: {
    code: 200, message: 'success', data: [{ id: '141', quantity: 2 }],
  } }))
  await page.route('**/order/generateConfirmOrder', route => route.fulfill({ json: {
    code: 200,
    message: 'success',
    data: {
      memberReceiveAddressList: [{
        id: 70001, memberId: 80001, name: '测试收件人', phoneNumber: '13800000000',
        defaultStatus: 1, province: '广东省', city: '深圳市', region: '南山区', detailAddress: '科技园 1 号',
      }],
      cartPromotionItemList: [{
        id: 141, memberId: 80001, memberNickname: 'purchase_e2e', productId: 910000,
        productSkuId: 911000, productSkuCode: 'SKU-ENT-910000-STD', productCategoryId: 900001,
        productName: '光域 Horizon Pro 14 英寸轻薄本', productSubTitle: '32GB + 1TB 企业办公配置',
        productBrand: '光域', productPic: '/static/temp/cate1.jpg', productSn: 'ENT-910000',
        productAttr: '[{"key":"规格","value":"标准版"}]', price: 6999, quantity: 2,
        promotionMessage: '企业会员价', reduceAmount: 200, realStock: 118, integration: 100,
        growth: 100, createDate: '', modifyDate: '', deleteStatus: 0,
      }],
      couponHistoryDetailList: [],
      calcAmount: { totalAmount: 13998, freightAmount: 0, promotionAmount: 200, payAmount: 13798 },
      integrationConsumeSetting: { id: 1, couponStatus: 1, deductionPerAmount: 100, maxPercentPerOrder: 50, useUnit: 100 },
      memberIntegration: 1200,
    },
  } }))
  await loginWithMockMember(page)

  await page.goto('/#/pages/order/createOrder?cartIds=%5B141%5D')
  await expect(page.getByTestId('selected-address')).toContainText('测试收件人')
  await expect(page.locator('.checkout-item')).toContainText('光域 Horizon Pro 14 英寸轻薄本')
  await expect(page.locator('.order-summary')).toContainText('¥13998.00')
  await expect(page.locator('.order-summary')).toContainText('¥13798.00')
  await expect(page.getByTestId('submit-order')).toBeEnabled()
  expect(await page.locator('body').innerText()).not.toContain('NaN')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBe(true)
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

test('desktop authentication pages use the marketplace layout and hide production SMS codes', async ({ page }) => {
  await page.goto('/#/pages/public/login')
  await expect(page.locator('.auth-shell')).toBeVisible()
  await expect(page.locator('.auth-benefits')).toContainText('安全登录')
  await expect(page.locator('.auth-card')).toContainText('账号登录')

  await page.route('**/sso/getAuthCode**', route => route.fulfill({ json: {
    code: 200, message: '验证码已发送', data: 'SENT',
  } }))
  await page.goto('/#/pages/public/register?mode=register')
  await expect(page.locator('.auth-shell')).toBeVisible()
  await expect(page.locator('.auth-card')).toContainText('创建商城账号')
  await uniInput(page, '请输入手机号').fill('13800000000')
  await page.locator('.get-code-btn').click()
  await expect(page.getByText('验证码已发送至 138****0000')).toBeVisible()
  await expect(page.getByText('验证码：SENT')).toHaveCount(0)
})

test('member center uses the desktop account workspace', async ({ page }) => {
  await page.route('**/cart/list**', route => route.fulfill({ json: {
    code: 200, message: 'success', data: [],
  } }))
  await page.route('**/order/list**', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { pageNum: 1, pageSize: 1, totalPage: 0, total: 0, list: [] },
  } }))
  await loginWithMockMember(page)
  await page.route('**/member/coupon/list**', route => route.fulfill({ json: {
    code: 200, message: 'success', data: [],
  } }))
  const memberCenterLink = page.locator('.mall-page .utility-links').getByText('会员中心', { exact: true })
  await expect(memberCenterLink).toBeVisible()
  await memberCenterLink.click()
  await expect(page).toHaveURL(/pages\/user\/user/)
  await expect(page.locator('.member-workspace')).toBeVisible()
  const workspace = await page.locator('.member-workspace').boundingBox()
  expect(workspace?.width).toBeGreaterThan(900)
  await expect(page.locator('.member-sidebar')).toContainText('Purchase E2E')
  await expect(page.locator('.account-overview')).toContainText('账户概览')
  await expect(page.locator('.order-dashboard')).toContainText('我的订单')
  await expect(page.locator('.service-grid')).toContainText('智能导购')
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
