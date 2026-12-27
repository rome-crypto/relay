import { defineConfig, devices } from '@playwright/test';

const port = process.env.RELAY_E2E_PORT ?? '41870';
const origin = `http://127.0.0.1:${port}`;

export default defineConfig({
  testDir: './tests',
  workers: 1,
  timeout: 45_000,
  expect: { timeout: 8_000 },
  reporter: 'line',
  use: { baseURL: origin, colorScheme: 'dark', trace: 'retain-on-failure' },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 800 } } },
    { name: 'mobile', use: { ...devices['iPhone 13'] } },
  ],
  webServer: {
    command: 'node tests/test-server.mjs',
    env: { RELAY_E2E_PORT: port },
    url: `${origin}/api/health`,
    timeout: 40_000,
    reuseExistingServer: false,
    gracefulShutdown: { signal: 'SIGTERM', timeout: 15_000 },
  },
});
