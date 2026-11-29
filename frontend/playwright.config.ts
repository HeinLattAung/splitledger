import { defineConfig, devices } from '@playwright/test'

/**
 * End-to-end tests: a real browser against the real web app and API.
 *
 * Locally they reuse the API on :8080 and the web app on :5173 if they're running (and start them if not).
 * In CI the workflow builds the API jar first, and runs PostgreSQL and Redis as services.
 */
const CI = !!process.env.CI

export default defineConfig({
  testDir: 'e2e',
  fullyParallel: true,
  forbidOnly: CI,
  retries: CI ? 1 : 0,
  reporter: CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: 'http://localhost:5173',
    // Skips the opening animation, so tests start on the page itself.
    reducedMotion: 'reduce',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'phone',
      // Locally, use the installed Google Chrome so no browser download is needed.
      use: { ...devices['Pixel 7'], ...(CI ? {} : { channel: 'chrome' }) },
    },
  ],
  webServer: [
    {
      command: 'java -jar ../target/splitledger-*.jar',
      url: 'http://localhost:8080/api/health',
      reuseExistingServer: !CI,
      timeout: 120_000,
    },
    {
      command: 'npm run dev -- --port 5173 --strictPort',
      url: 'http://localhost:5173',
      reuseExistingServer: !CI,
      timeout: 60_000,
    },
  ],
})
