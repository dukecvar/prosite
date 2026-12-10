import { defineConfig, devices } from '@playwright/test'

// The stack (backend + built frontend) is started externally; see deploy/ and README.
// Playwright only starts the local GitHub/Turnstile stub used by e2e/admin.spec.ts.
export default defineConfig({
  testDir: 'e2e',
  reporter: 'list',
  use: {
    baseURL: process.env.BASE_URL ?? 'http://localhost:8080',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: 'node e2e/stub-server.mjs',
    url: 'http://127.0.0.1:9099/user',
    reuseExistingServer: true,
    stdout: 'ignore',
    stderr: 'pipe',
  },
})
