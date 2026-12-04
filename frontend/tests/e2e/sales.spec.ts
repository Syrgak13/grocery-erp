import { expect, test } from '@playwright/test'

// Sprint 5 на настоящем backend: приёмка 24 → продажа 2 → продажа 1 с обрывом сети после записи (AC-POS-04) → остаток 21.
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `sale-${suffix}`, password: 'Kassa-Talas-2026' }

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('receipt, sale and a resent sale after a network drop change stock once', async ({ page }) => {
  await page.goto('/register')
  await page.getByLabel('Название магазина').fill(`Ак-Суу ${suffix}`)
  await page.getByLabel('Ваше имя').fill('Айгуль Токтосунова')
  await page.getByLabel('Логин').fill(owner.login)
  await page.getByLabel('Пароль', { exact: true }).fill(owner.password)
  await page.getByLabel('Повтор пароля').fill(owner.password)
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Зарегистрировать' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)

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
  await page.getByLabel(/^Количество/).fill('24')
  await page.getByLabel('Цена закупки').fill('38,5')
  if (await page.getByLabel('Годен до').count()) {
    await page.getByLabel('Годен до').fill(inDays(10))
  }
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  // Продажа 2 шт наличными, сдача с 200
  await nav.getByRole('link', { name: 'Касса' }).click()
  const scanner = page.getByLabel('Штрихкод или название')
  await scanner.fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByRole('button', { name: 'Увеличить: Кефир 1 л' }).click()
  await expect(page.getByTestId('pos-total')).toContainText('110,00')
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  await page.keyboard.press('F9')
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Получено, сом').fill('200')
  await expect(dialog.getByTestId('change')).toContainText('90,00')
  await dialog.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Продажа проведена')).toBeVisible()
  await expect(page.getByText('Не является фискальным чеком').first()).toBeVisible()
  await page.getByRole('button', { name: 'Новая продажа' }).click()

  // AC-POS-04: сервер записал продажу, но ответ потерян; повтор с тем же ключом не создаёт вторую
  await scanner.fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  let dropped = false
  await page.route('**/api/v1/sales', async (route) => {
    if (route.request().method() !== 'POST' || dropped) return route.fallback()
    dropped = true
    await route.fetch()
    await route.abort('internetdisconnected')
  })
  await page.getByRole('button', { name: /Оплата/ }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Продажа не подтверждена')).toBeVisible()
  await page.reload()
  await page.getByRole('button', { name: 'Отправить ещё раз' }).click()
  await expect(page.getByText('Продажа проведена')).toBeVisible()
  await expect(page.getByRole('status').getByText('Чек № 2')).toBeVisible()

  await nav.getByRole('link', { name: 'Продажи' }).click()
  await expect(page.getByRole('link', { name: '2', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: '3', exact: true })).toHaveCount(0)

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Кефир 1 л' }).click()
  await page.getByRole('tab', { name: 'Партии' }).click()
  await expect(page.getByRole('row', { name: /№ 1/ })).toContainText('21 шт')
})
