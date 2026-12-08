import { expect, test as base } from '@playwright/test'

/**
 * CSP tripwire: collects securitypolicyviolation events and CSP console errors on every page and
 * fails the test in teardown if any occurred, so a blocked script/style/font can't pass silently.
 */
export const test = base.extend<{ cspViolations: string[] }>({
  cspViolations: [
    async ({ page }, use) => {
      const violations: string[] = []
      await page.exposeFunction('__reportCsp', (msg: string) => violations.push(msg))
      await page.addInitScript(() => {
        document.addEventListener('securitypolicyviolation', (e) => {
          ;(window as unknown as { __reportCsp: (m: string) => void }).__reportCsp(
            `${e.violatedDirective} blocked ${e.blockedURI || 'inline'}`,
          )
        })
      })
      page.on('console', (m) => {
        const t = m.text()
        if (/Content Security Policy|Refused to/i.test(t)) violations.push(t)
      })
      await use(violations)
      expect(violations, 'CSP violations').toEqual([])
    },
    { auto: true },
  ],
})
export { expect }
