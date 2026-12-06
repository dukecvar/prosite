import { expect, test } from '@playwright/test'

test('about loads by default with name in panel', async ({ page }) => {
  await page.goto('/')
  await expect(page).toHaveURL(/\/about$/)
  await expect(page.getByRole('complementary').getByRole('heading', { name: 'Duke Cvar' })).toBeVisible()
  await expect(page.getByRole('main')).toBeVisible()
})

test('hover over Resume reveals Brief and Full, and clicking Brief shows the brief resume', async ({ page }) => {
  await page.goto('/about')
  const nav = page.getByRole('navigation', { name: 'Primary' })
  await nav.getByRole('button', { name: 'Resume' }).hover()
  await expect(nav.getByRole('link', { name: 'Brief' })).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Full' })).toBeVisible()
  await nav.getByRole('link', { name: 'Brief' }).click()
  await expect(page).toHaveURL(/\/resume\/brief$/)
  await expect(page.getByRole('heading', { name: 'Resume (brief)' })).toBeVisible()
})

test('projects and contact pages are reachable from the nav', async ({ page }) => {
  await page.goto('/about')
  const nav = page.getByRole('navigation', { name: 'Primary' })
  await nav.getByRole('button', { name: 'Projects' }).hover()
  await nav.getByRole('link', { name: 'All projects' }).click()
  await expect(page).toHaveURL(/\/projects$/)
  await expect(page.getByRole('heading', { name: 'Projects', level: 1 })).toBeVisible()
  await nav.getByRole('button', { name: 'Contact' }).hover()
  await nav.getByRole('link', { name: 'Contact details' }).click()
  await expect(page).toHaveURL(/\/contact$/)
  await expect(page.getByRole('heading', { name: 'Contact', level: 1 })).toBeVisible()
})

test('theme toggle switches data-theme and survives reload', async ({ page }) => {
  await page.goto('/about')
  const html = page.locator('html')
  await expect(html).toHaveAttribute('data-theme', /^(dark|light)$/)
  const before = (await html.getAttribute('data-theme')) as 'dark' | 'light'
  const after = before === 'dark' ? 'light' : 'dark'
  await page.getByRole('button', { name: /switch to .* theme/i }).click()
  await expect(html).toHaveAttribute('data-theme', after)
  await page.reload()
  await expect(html).toHaveAttribute('data-theme', after)
})

test('link-preview tags present in the raw HTML of /resume/brief', async ({ request }) => {
  const res = await request.get('/resume/brief')
  expect(res.ok()).toBeTruthy()
  const html = await res.text()
  expect(html).toMatch(/<title>[^<]+<\/title>/)
  expect(html).toMatch(/<meta[^>]+name="description"[^>]+content="[^"]+"/)
  for (const prop of ['og:title', 'og:image', 'og:url']) {
    expect(html).toMatch(new RegExp(`<meta[^>]+property="${prop}"[^>]+content="[^"]+"`))
  }
  expect(html).not.toContain('hidden@example.invalid')
  expect(html).not.toContain('555-010-0100')
  expect(html).not.toMatch(/[\w.+-]+@[\w-]+(\.[\w-]+)+/)
  expect(html).not.toMatch(/\(?\b\d{3}\)?[\s.-]\d{3}[\s.-]\d{4}\b/)
})

for (const path of ['/about', '/contact', '/resume/brief']) {
  test(`no email address or phone number in the raw HTML of ${path}`, async ({ request }) => {
    const html = await (await request.get(path)).text()
    expect(html).not.toContain('hidden@example.invalid')
    expect(html).not.toContain('555-010-0100')
    expect(html).not.toMatch(/[\w.+-]+@[\w-]+(\.[\w-]+)+/)
    expect(html).not.toMatch(/\(?\b\d{3}\)?[\s.-]\d{3}[\s.-]\d{4}\b/)
  })
}

test('unknown route shows the not-found page', async ({ page }) => {
  await page.goto('/no-such-page')
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible()
})

test.describe('mobile', () => {
  test.use({ viewport: { width: 375, height: 812 } })
  test('mobile layout: hamburger opens drawer and page does not scroll horizontally', async ({ page }) => {
    await page.goto('/about')
    const panel = page.locator('#side-panel')
    await expect(panel).not.toBeInViewport()
    await page.getByRole('button', { name: 'Menu' }).click()
    await expect(panel).toBeInViewport()
    await expect(page.getByRole('navigation', { name: 'Primary' })).toBeVisible()
    const noHScroll = await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)
    expect(noHScroll).toBe(true)
  })
})
