import { defineConfig, devices } from '@playwright/test'

// End-to-end tests drive the real app in a browser against a REAL local backend and database.
// Before running: PostgreSQL + backend are up (see README) and .env has the OPSPILOT_BOOTSTRAP_SUPER_ADMIN_*
// and OPSPILOT_DEMO_PASSWORD values. Each run registers its own fresh organization, so runs never collide.
export default defineConfig({
  testDir: './e2e',
  globalSetup: './e2e/global-setup.ts',
  fullyParallel: false, // the tests share one seeded organization and walk one story in order
  workers: 1,
  retries: 0,
  reporter: [['list']],
  use: {
    baseURL: 'http://localhost:5173',
    trace: 'off',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 800 } } },
  ],
  webServer: {
    command: 'npm run dev -- --port 5173 --strictPort',
    url: 'http://localhost:5173',
    reuseExistingServer: true,
    timeout: 60_000,
  },
})
