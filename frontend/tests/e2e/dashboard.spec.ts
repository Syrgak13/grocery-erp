import { expect, test } from '@playwright/test'
import { registerStore } from './register'

// Sprint 10 на настоящем backend: журнал аудита (FR-212, AC-AUD-04 в упрощённом виде — фильтр по типу события
// с раскрытием «было/стало») и панель владельца на телефоне 360 × 640 (FR-175, AC-DASH-05, AC-DASH-04).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `dash-${suffix}`, password: 'Kassa-Talas-2026' }

test('audit log filter and details; owner dashboard at 360 px without horizontal scroll', async ({ page }) => {
  test.setTimeout(180_000)
  await registerStore(page, { store: `Токмок ${suffix}`, name: 'Айгуль Токтосунова', login: owner.login, password: owner.password })

  const nav = page.getByRole('navigation')
  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Айран 0,5 л')
  await page.getByLabel('Розничная цена, сом').fill('40')
  await page.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('heading', { name: 'Айран 0,5 л' })).toBeVisible()

  await nav.getByRole('link', { name: 'Журнал' }).click()
  await expect(page.getByRole('heading', { name: 'Журнал действий' })).toBeVisible()
  await expect(page.getByTestId('audit-row').first()).toBeVisible()
  await page.getByLabel('Событие').selectOption({ label: 'Товар создан' })
  await expect(page.getByTestId('audit-row')).toHaveCount(1)
  await expect(page.getByTestId('audit-row')).toContainText('Айгуль Токтосунова')
  await page.getByRole('button', { name: 'Подробности' }).click()
  await expect(page.getByTestId('audit-details')).toContainText('Айран 0,5 л')

  // Телефон: нет горизонтальной прокрутки, текст виджетов не мельче 14 px
  await page.setViewportSize({ width: 360, height: 640 })
  await page.goto('/dashboard')
  await expect(page.getByTestId('dash-expiry')).toBeVisible()
  await expect(page.getByTestId('dash-revenue-today')).toBeVisible()
  // Код страницы передаётся строкой: tsconfig для e2e собирается без библиотеки DOM
  const overflow = await page.evaluate<number>('document.documentElement.scrollWidth - document.documentElement.clientWidth')
  expect(overflow).toBeLessThanOrEqual(0)
  const smallest = await page.evaluate<number>(`Math.min(...Array.from(document.querySelectorAll('main p, main a, main span, main li'))
    .filter((el) => (el.textContent ?? '').trim() !== '' && el.getClientRects().length > 0)
    .map((el) => parseFloat(getComputedStyle(el).fontSize)))`)
  expect(smallest).toBeGreaterThanOrEqual(14)

  // AC-DASH-04: виджет «Истёкших партий» открывает список сроков с фильтром
  await page.getByTestId('dash-expiry').getByRole('link', { name: /Истёкших партий/ }).click()
  await expect(page).toHaveURL(/\/expiry\?group=EXPIRED$/)
  await expect(page.getByTestId('expiry-group-filter')).toContainText('Истёкшие')
})
