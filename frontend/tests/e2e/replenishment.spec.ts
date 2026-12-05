import { expect, test } from '@playwright/test'
import { backdateSales, canBackdate } from './db'
import { registerStore } from './register'

// Sprint 9 на настоящем backend: продажи → рекомендация с объяснением → заказ с изменённым количеством →
// «Заказано» → частичная приёмка по заказу → ожидается остаток (FR-191–FR-195, FR-057–FR-059).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')
test.skip(!canBackdate, 'нужен доступ к базе стека: E2E_DB_EXEC=1')

const suffix = Date.now().toString(36)
const owner = { login: `repl-${suffix}`, password: 'Kassa-Talas-2026' }

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('sales → recommendation with explanation → order → ordered → partial receipt → remaining expected', async ({ page }) => {
  test.setTimeout(180_000)
  await registerStore(page, { store: `Нарын ${suffix}`, name: 'Нурлан Абдыкадыров', login: owner.login, password: owner.password })

  const nav = page.getByRole('navigation')
  await nav.getByRole('link', { name: 'Поставщики' }).click()
  await page.getByRole('button', { name: 'Добавить поставщика' }).click()
  await page.getByRole('dialog').getByLabel(/^Название/).fill('ОсОО Шоро')
  await page.getByRole('dialog').getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('row', { name: /ОсОО Шоро/ })).toBeVisible()

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Кефир 1 л')
  await page.getByLabel('Розничная цена, сом').fill('55')
  await page.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('heading', { name: 'Кефир 1 л' })).toBeVisible()

  await nav.getByRole('link', { name: 'Приёмка' }).click()
  await page.getByRole('link', { name: 'Новая приёмка' }).click()
  await page.getByLabel(/^Поставщик/).selectOption({ label: 'ОсОО Шоро' })
  await page.getByLabel('Добавить товар').fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByLabel(/^Количество/).fill('30')
  await page.getByLabel('Цена закупки').fill('38,5')
  if (await page.getByLabel('Годен до').count()) await page.getByLabel('Годен до').fill(inDays(60))
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  // Продажа 28 шт → после сдвига на 3 дня назад: D = 28 / 28 = 1 в день, остаток 2
  await nav.getByRole('link', { name: 'Касса' }).click()
  await page.getByLabel('Штрихкод или название').fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByLabel('Количество: Кефир 1 л').fill('28')
  await expect(page.getByTestId('pos-total')).toContainText(/1\s?540,00/)
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  await page.getByRole('button', { name: /Оплата/ }).click()
  await page.getByRole('dialog').getByLabel('Получено, сом').fill('1540')
  await page.getByRole('dialog').getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Продажа проведена')).toBeVisible()
  backdateSales(owner.login)

  // Рекомендация: T = 1 × (2 + 7) + 2 = 11, A = 2 → нужно 9
  await nav.getByRole('link', { name: 'Пополнение' }).click()
  const group = page.getByTestId('replenishment-group').filter({ hasText: 'ОсОО Шоро' })
  const row = group.getByTestId('replenishment-row').filter({ hasText: 'Кефир 1 л' })
  await expect(row).toContainText('9 шт')
  await expect(row).toContainText('Срочно')
  await row.getByRole('button', { name: 'Почему столько' }).click()
  await expect(group).toContainText('Средние продажи — 1 в день за 28 дн.')
  await expect(group).toContainText('Не хватает: 11 − (2 + 0) = 9.')
  await group.getByLabel('Количество Кефир 1 л').fill('12')
  await group.getByRole('button', { name: 'Создать заказ' }).click()

  // Карточка заказа: заказано 12, рекомендация 9 сохранена (FR-194)
  await expect(page.getByRole('heading', { name: 'Заказ № 1' })).toBeVisible()
  await expect(page.getByText('изменено: рекомендовано 9')).toBeVisible()
  await page.getByRole('button', { name: 'Заказано' }).click()
  await page.getByRole('dialog').getByLabel('Ожидаемая дата').fill(inDays(2))
  await page.getByRole('dialog').getByRole('button', { name: 'Подтвердить' }).click()

  // Приёмка по заказу: 8 из 12
  await page.getByRole('link', { name: 'Принять по заказу' }).click()
  await expect(page.getByText(/Приёмка по заказу № 1/)).toBeVisible()
  await expect(page.getByLabel(/^Количество/)).toHaveValue('12')
  await page.getByLabel(/^Количество/).fill('8')
  if (await page.getByLabel('Годен до').count()) await page.getByLabel('Годен до').fill(inDays(60))
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 2' })).toBeVisible()

  // Ожидается остаток 4
  await nav.getByRole('link', { name: 'Заказы поставщикам' }).click()
  await page.getByRole('tab', { name: 'Ожидаемые поставки' }).click()
  const expected = page.getByTestId('expected-delivery')
  await expect(expected).toContainText('Частично принят')
  await expect(expected).toContainText('Кефир 1 л — 4 шт')
})
