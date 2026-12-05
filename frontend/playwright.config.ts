import { defineConfig, devices } from '@playwright/test'

// E2E (NFR-090). Без E2E_BASE_URL — собранная статика через `vite preview` (её прокси ведёт /api на
// localhost:8080, где должен работать backend). В CI задание e2e поднимает весь стек Docker Compose
// и передаёт E2E_BASE_URL — тогда тесты идут через Nginx, как у пользователя.
const externalBaseUrl = process.env.E2E_BASE_URL

// NFR-090: короткий набор (вход, касса, пополнение) ещё и в Firefox и WebKit — только в CI (E2E_EXTRA_BROWSERS=1),
// полный набор остаётся в Chromium, иначе CI станет втрое дольше (план Sprint 10, вопрос 3).
const shortSet = ['**/auth.spec.ts', '**/sales.spec.ts', '**/replenishment.spec.ts', '**/smoke.spec.ts']
const extraBrowsers = process.env.E2E_EXTRA_BROWSERS
  ? [
      { name: 'firefox', testMatch: shortSet, use: { ...devices['Desktop Firefox'] } },
      {
        name: 'webkit',
        testMatch: shortSet,
        // WebKit на Linux не хранит Secure-cookie сеанса по http://localhost — в CI он идёт через HTTPS
        // (infra/e2e/tls-proxy.sh, самоподписанный сертификат на время прогона)
        use: {
          ...devices['Desktop Safari'],
          ...(process.env.E2E_WEBKIT_BASE_URL ? { baseURL: process.env.E2E_WEBKIT_BASE_URL, ignoreHTTPSErrors: true } : {}),
        },
      },
    ]
  : []

export default defineConfig({
  testDir: 'tests/e2e',
  fullyParallel: false,
  workers: 1,
  reporter: 'list',
  use: {
    baseURL: externalBaseUrl ?? 'http://localhost:4173',
    trace: 'off',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        ...(process.env.PW_CHROMIUM_PATH ? { launchOptions: { executablePath: process.env.PW_CHROMIUM_PATH } } : {}),
      },
    },
    ...extraBrowsers,
  ],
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
