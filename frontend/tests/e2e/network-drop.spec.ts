import { expect, test } from '@playwright/test'
import { registerStore } from './register'

// NFR-012: 100 обрывов сети на кассе. Сервер проводит продажу, ответ теряется; кассир отправляет ещё раз
// (каждый десятый раз — после перезагрузки страницы: корзина и ключ идемпотентности хранятся на устройстве).
// Итог — ровно 100 чеков и остаток, уменьшенный ровно на 100: ни одного дубля.
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `drop-${suffix}`, password: 'Kassa-Batken-2026' }
const DROPS = Number(process.env.E2E_NETWORK_DROPS ?? 100)

test(`${DROPS} network drops after the server posted the sale create no duplicates`, async ({ page }) => {
  test.setTimeout(DROPS * 6_000 + 120_000)
  await registerStore(page, { store: `Баткен ${suffix}`, name: 'Нурлан Абдыкадыров', login: owner.login, password: owner.password })

  const nav = page.getByRole('navigation')
  await nav.getByRole('link', { name: 'Поставщики' }).click()
  await page.getByRole('button', { name: 'Добавить поставщика' }).click()
  await page.getByRole('dialog').getByLabel(/^Название/).fill('ОсОО Баткен Чай')
  await page.getByRole('dialog').getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('row', { name: /Баткен Чай/ })).toBeVisible()

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Чай зелёный 100 г')
  await page.getByLabel('Розничная цена, сом').fill('95')
  await page.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('heading', { name: 'Чай зелёный 100 г' })).toBeVisible()

  await nav.getByRole('link', { name: 'Приёмка' }).click()
  await page.getByRole('link', { name: 'Новая приёмка' }).click()
  await page.getByLabel(/^Поставщик/).selectOption({ label: 'ОсОО Баткен Чай' })
  await page.getByLabel('Добавить товар').fill('чай')
  await page.getByRole('button', { name: /Чай зелёный 100 г/ }).click()
  await page.getByLabel(/^Количество/).fill(String(DROPS * 2))
  await page.getByLabel('Цена закупки').fill('70')
  if (await page.getByLabel('Годен до').count()) {
    await page.getByLabel('Годен до').fill(new Date(Date.now() + 365 * 86_400_000).toISOString().slice(0, 10))
  }
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  let dropNext = false
  let dropped = 0
  await page.route('**/api/v1/sales', async (route) => {
    if (route.request().method() !== 'POST' || !dropNext) return route.fallback()
    dropNext = false
    await route.fetch()
    dropped++
    await route.abort('internetdisconnected')
  })

  await nav.getByRole('link', { name: 'Касса' }).click()
  const scanner = page.getByLabel('Штрихкод или название')
  for (let i = 1; i <= DROPS; i++) {
    await scanner.fill('чай')
    await page.getByRole('button', { name: /Чай зелёный 100 г/ }).click()
    await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
    await page.getByRole('button', { name: /Оплата/ }).click()
    dropNext = true
    await page.getByRole('dialog').getByRole('button', { name: 'Провести' }).click()
    await expect(page.getByText('Продажа не подтверждена')).toBeVisible()
    if (i % 10 === 0) await page.reload()
    await page.getByRole('button', { name: 'Отправить ещё раз' }).click()
    await expect(page.getByText('Продажа проведена')).toBeVisible()
    await expect(page.getByRole('status').getByText(`Чек № ${i}`)).toBeVisible()
    await page.getByRole('button', { name: 'Новая продажа' }).click()
  }
  expect(dropped).toBe(DROPS)

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Чай зелёный 100 г' }).click()
  await page.getByRole('tab', { name: 'Партии' }).click()
  await expect(page.getByRole('row', { name: /№ 1/ })).toContainText(`${DROPS} шт`)
})
