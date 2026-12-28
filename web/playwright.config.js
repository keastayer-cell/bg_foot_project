import { defineConfig, devices } from '@playwright/test'

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  reporter: 'line',
  use: {
    baseURL: 'http://127.0.0.1:4173',
    trace: 'retain-on-failure',
  },
  projects: [
    {
      name: 'desktop-chromium',
      testIgnore: /mobile-layout\.spec\.js/,
      use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } },
    },
    {
      name: 'android-compact',
      metadata: { mobile: true, platform: 'android' },
      use: { ...devices['Galaxy S9+'], browserName: 'chromium', viewport: { width: 360, height: 800 } },
    },
    {
      name: 'android-modern',
      metadata: { mobile: true, platform: 'android' },
      testMatch: /mobile-layout\.spec\.js/,
      use: { ...devices['Pixel 7'], browserName: 'chromium' },
    },
    {
      name: 'ios-compact',
      metadata: { mobile: true, platform: 'ios' },
      use: { ...devices['iPhone SE'], browserName: 'webkit', viewport: { width: 390, height: 844 } },
    },
    {
      name: 'ios-modern',
      metadata: { mobile: true, platform: 'ios' },
      testMatch: /mobile-layout\.spec\.js/,
      use: { ...devices['iPhone 13'], browserName: 'webkit' },
    },
  ],
  webServer: {
    command: 'npm run dev -- --host 127.0.0.1 --port 4173',
    url: 'http://127.0.0.1:4173',
    reuseExistingServer: !process.env.CI,
  },
})
