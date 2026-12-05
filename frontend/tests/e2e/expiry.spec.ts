import { expect, test } from '@playwright/test'
import { registerStore } from './register'

// Sprint 8 на настоящем backend: приёмка с близким сроком → риск CRITICAL → уценка из центра действий →
// действие выполнено (FR-141–FR-143, FR-182–FR-185).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `exp-${suffix}`, password: 'Kassa-Talas-2026' }

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('near expiry receipt → CRITICAL risk → markdown from the action center', async ({ page }) => {
  await registerStore(page, { store: `Талас ${suffix}`, name: 'Айбек Жумабеков', login: owner.login, password: owner.password })

  const nav = page.getByRole('navigation')
  await nav.getByRole('link', { name: 'Поставщики' }).click()
  await page.getByRole('button', { name: 'Добавить поставщика' }).click()
  await page.getByRole('dialog').getByLabel(/^Название/).fill('ОсОО Сүт')
  await page.getByRole('dialog').getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('row', { name: /ОсОО Сүт/ })).toBeVisible()

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Йогурт 0,5 л')
  await page.getByLabel('Розничная цена, сом').fill('70')
  await page.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('heading', { name: 'Йогурт 0,5 л' })).toBeVisible()

  await nav.getByRole('link', { name: 'Приёмка' }).click()
  await page.getByRole('link', { name: 'Новая приёмка' }).click()
  await page.getByLabel(/^Поставщик/).selectOption({ label: 'ОсОО Сүт' })
  await page.getByLabel('Добавить товар').fill('йогурт')
  await page.getByRole('button', { name: /Йогурт 0,5 л/ }).click()
  await page.getByLabel(/^Количество/).fill('12')
  await page.getByLabel('Цена закупки').fill('45')
  await page.getByLabel('Годен до').fill(inDays(2))
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  // Продаж нет (D = 0): весь остаток под риском, срок ≤ 3 дн. → CRITICAL
  await nav.getByRole('link', { name: 'Сроки' }).click()
  await page.getByRole('tab', { name: 'Риск' }).click()
  const row = page.getByRole('row', { name: /Йогурт 0,5 л/ })
  await expect(row).toContainText('Критический')
  await expect(row).toContainText('540,00') // 12 × 45,00 по средней себестоимости
  await row.getByRole('button', { name: 'Объяснение' }).click()
  await expect(row).toContainText('продаж не было (D = 0)')

  await page.getByRole('tab', { name: 'Центр действий' }).click()
  const item = page.getByTestId('expiry-action-item').filter({ hasText: 'Йогурт 0,5 л' })
  await item.getByRole('button', { name: 'Уценить' }).click()
  await page.getByRole('dialog').getByLabel('Цена уценки, сом').fill('49')
  await page.getByRole('dialog').getByRole('button', { name: 'Подтвердить' }).click()
  await expect(item).toContainText('Выполнено: Уценить — Айбек Жумабеков')
  await expect(item).toContainText('Уценена')
  await expect(item.getByRole('button', { name: 'Уценить' })).toBeDisabled()

  await nav.getByRole('link', { name: 'Панель' }).click()
  await expect(page.getByTestId('dash-expiry')).toContainText('540,00')
})
