import type { Page } from '@playwright/test'
import { expect, test } from './csp'

// Needs the backend started with the e2e admin settings and a fresh database (the inbox must be
// empty before the run), plus internet access for the real Turnstile widget script. See README.
test.skip(!process.env.E2E_ADMIN, 'needs backend started with the e2e admin settings (see README)')

// The message sent in one test is read and deleted by the admin test, so run these in order.
test.describe.configure({ mode: 'serial' })

const subject = `E2E hello ${Date.now()}`
const body = 'Hello from the end-to-end test.\nSecond line.'

/** Waits for the real Turnstile widget (always-pass test site key) to verify this browser. */
async function verifyCaptcha(page: Page) {
  const slot = page.getByTestId('captcha-slot')
  await expect
    .poll(() => page.frames().some((f) => f.url().startsWith('https://challenges.cloudflare.com/')), {
      message: 'Turnstile iframe loaded',
      timeout: 20_000,
    })
    .toBe(true)
  await expect(slot.getByText('Verified')).toBeVisible({ timeout: 30_000 })
}

const origin = (page: Page) => new URL(page.url()).origin

test('visitor: contact details appear only after the captcha passes', async ({ page }) => {
  await page.goto('/contact')
  const main = page.getByRole('main')
  await expect(main.getByText('Verify to view')).toHaveCount(2)
  await expect(main.locator('a[href^="mailto:"], a[href^="tel:"]')).toHaveCount(0)

  await verifyCaptcha(page)
  const mail = main.locator('a[href^="mailto:"]')
  const tel = main.locator('a[href^="tel:"]')
  await expect(mail).toBeVisible()
  await expect(tel).toBeVisible()
  await expect(main.getByText('Verify to view')).toHaveCount(0)
  const email = (await mail.textContent())?.trim() ?? ''
  const phone = (await tel.textContent())?.trim() ?? ''
  expect(email).toContain('@')
  expect(phone).not.toBe('')

  await page.reload()
  await expect(main.locator('a[href^="mailto:"]')).toHaveText(email)
  await expect(main.locator('a[href^="tel:"]')).toHaveText(phone)

  // The server-rendered HTML never carries contact details, even for a verified browser.
  const html = await (await page.request.get('/about')).text()
  expect(html).not.toContain('mailto:')
  expect(html).not.toContain('tel:')
  expect(html).not.toContain(email)
  expect(html).not.toContain(phone)
})

test('Message Me: a verified visitor can send a message', async ({ page }) => {
  await page.goto('/contact/message')
  await expect(page.getByRole('button', { name: 'Send' })).toBeDisabled()
  await verifyCaptcha(page)
  await page.getByLabel('Your name', { exact: true }).fill('E2E Visitor')
  await page.getByLabel('Your email', { exact: true }).fill('visitor@example.com')
  await page.getByLabel('Subject', { exact: true }).fill(subject)
  await page.getByLabel('Message', { exact: true }).fill(body)
  await page.getByRole('button', { name: 'Send' }).click()
  await expect(page.getByRole('status')).toHaveText('Your message has been sent')
})

test('admin: login, inbox, edit, leak guard and logout', async ({ page }) => {
  const nav = page.getByRole('navigation', { name: 'Primary' })
  await page.goto('/about')
  await nav.getByRole('link', { name: 'Login' }).click()

  // Stub GitHub sends the browser straight back; the callback redirects to / (-> /about).
  await expect(page).toHaveURL(/\/about$/)
  await expect(nav.getByRole('button', { name: 'Logout' })).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Login' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: 'Edit location' })).toHaveText('(edit)')
  await expect(page.getByRole('link', { name: 'Edit name' })).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Messages (1)' })).toBeVisible()

  // Inbox: open, read, mark unread, delete with confirmation.
  await nav.getByRole('link', { name: 'Messages (1)' }).click()
  await expect(page).toHaveURL(/\/admin\/messages$/)
  await page.getByRole('main').getByRole('link', { name: new RegExp(subject) }).click()
  await expect(page.getByRole('heading', { name: subject })).toBeVisible()
  await expect(page.locator('.message-body')).toHaveText(body)
  await expect(page.getByText('visitor@example.com')).toBeVisible()
  // Opening it marks it read.
  await expect(page.getByRole('button', { name: 'Mark as unread' })).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Messages', exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Mark as unread' }).click()
  await expect(page.getByRole('button', { name: 'Mark as read' })).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Messages (1)' })).toBeVisible()
  await page.getByRole('button', { name: 'Delete' }).click()
  const confirm = page.getByRole('group', { name: 'Confirm delete' })
  await expect(confirm).toContainText('Delete this message?')
  await confirm.getByRole('button', { name: 'Confirm' }).click()
  await expect(page).toHaveURL(/\/admin\/messages$/)
  await expect(page.getByRole('heading', { name: 'Messages', level: 1 })).toBeVisible()
  await expect(page.getByRole('main').getByRole('link', { name: new RegExp(subject) })).toHaveCount(0)
  await expect(nav.getByRole('link', { name: 'Messages', exact: true })).toBeVisible()

  // Current content (incl. the seeded fake email) straight from the database via the admin API.
  const contentRes = await page.request.get('/api/admin/content')
  expect(contentRes.status()).toBe(200)
  const content = (await contentRes.json()) as { location: string; email: string }
  const originalLocation = content.location
  const seededEmail = content.email
  expect(seededEmail).toContain('@')

  // Edit the location, see it in the panel, then put the original back.
  const panelLocation = page.locator('#side-panel .panel-location')
  const tempLocation = `E2E Testville ${Date.now()}`
  try {
    await page.getByRole('link', { name: 'Edit location' }).click()
    await expect(page).toHaveURL(/\/admin\/edit\/location$/)
    const field = page.getByLabel('Location', { exact: true })
    await expect(field).toHaveValue(originalLocation)
    await field.fill(tempLocation)
    await page.getByRole('button', { name: 'Save' }).click()
    await expect(page.getByRole('status')).toHaveText('Saved')
    await expect(panelLocation).toHaveText(tempLocation)

    await field.fill(originalLocation)
    await page.getByRole('button', { name: 'Save' }).click()
    await expect(page.getByRole('status')).toHaveText('Saved')
    await expect(panelLocation).toHaveText(originalLocation)
  } finally {
    // Restore even if the UI steps failed half-way.
    const restore = await page.request.post('/api/userinfo', {
      headers: { Origin: origin(page) },
      data: { location: originalLocation },
    })
    expect(restore.status(), 'location restored').toBe(200)
  }

  // Leak guard: a bio containing the literal email is rejected under bioMd (there is no bio editor
  // in the UI, so this goes through the API with the browser's admin session) ...
  const bioRes = await page.request.post('/api/userinfo', {
    headers: { Origin: origin(page) },
    data: { bioMd: `Mail me at ${seededEmail.toUpperCase()}` },
  })
  expect(bioRes.status()).toBe(422)
  const bioErr = (await bioRes.json()) as { fields: Record<string, string> }
  expect(bioErr.fields.bioMd).toBe('Contains your email address; use {{email}}')

  // ... and the same guard shows as a field error in the resume editor.
  await page.goto('/admin/edit/brief')
  const resume = page.getByLabel('Brief resume (Markdown)', { exact: true })
  await expect(resume).toBeVisible()
  await resume.fill(`Reach me at ${seededEmail}`)
  await page.getByRole('button', { name: 'Save' }).click()
  await expect(page.locator('#edit-briefResumeMd-error')).toHaveText('Contains your email address; use {{email}}')
  await expect(resume).toHaveAttribute('aria-invalid', 'true')

  // Log out.
  await nav.getByRole('button', { name: 'Logout' }).click()
  await expect(page).toHaveURL(/\/about$/)
  await expect(nav.getByRole('link', { name: 'Login' })).toBeVisible()
  await expect(nav.getByRole('button', { name: 'Logout' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: 'Edit location' })).toHaveCount(0)
  expect((await page.request.get('/api/admin/content')).status()).toBe(401)
})

test('a logged-out visit to an admin page lands on /about', async ({ page }) => {
  await page.goto('/admin/edit/location')
  await expect(page).toHaveURL(/\/about$/)
  await expect(page.getByRole('link', { name: 'Edit location' })).toHaveCount(0)
})
