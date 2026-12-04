import { defineConfig, devices } from '@playwright/test'

// E2E (NFR-090). Без E2E_BASE_URL — собранная статика через `vite preview` (её прокси ведёт /api на
// localhost:8080, где должен работать backend). В CI задание e2e поднимает весь стек Docker Compose
// и передаёт E2E_BASE_URL — тогда тесты идут через Nginx, как у пользователя.
const externalBaseUrl = process.env.E2E_BASE_URL

export default defineConfig({
  testDir: 'tests/e2e',
  fullyParallel: false,
  workers: 1,
  reporter: 'list',
  use: {
    baseURL: externalBaseUrl ?? 'http://localhost:4173',
    trace: 'off',
    ...(process.env.PW_CHROMIUM_PATH ? { launchOptions: { executablePath: process.env.PW_CHROMIUM_PATH } } : {}),
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  ...(externalBaseUrl
    ? {}
    : {
        webServer: {
          command: 'npm run preview -- --port 4173 --strictPort',
          url: 'http://localhost:4173',
          reuseExistingServer: !process.env.CI,
        },
      }),
})
