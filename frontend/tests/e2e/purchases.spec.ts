import { expect, test } from '@playwright/test'

// Sprint 3 на настоящем backend: поставщик → товар → приёмка → остаток, партия и себестоимость в карточке.
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `receipt-${suffix}`, password: 'Kassa-Talas-2026' }

function inDays(days: number): string {
  const date = new Date(Date.now() + days * 86_400_000)
  return date.toISOString().slice(0, 10)
}

test('owner receives goods and sees stock, batch and average cost', async ({ page }) => {
  await page.goto('/register')
  await page.getByLabel('Название магазина').fill(`Береке ${suffix}`)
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
  await page.getByRole('dialog').getByLabel(/^Срок поставки/).fill('2')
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
  await expect(page.getByText(/Итого/)).toContainText('924,00')
  await page.getByRole('button', { name: 'Провести' }).click()

  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()
  await expect(page.getByText('Партия № 1')).toBeVisible()

  await page.getByRole('link', { name: 'Кефир 1 л' }).click()
  await expect(page.getByRole('tab', { name: 'Партии' })).toHaveAttribute('aria-selected', 'true')
  await expect(page.getByRole('row', { name: /№ 1/ })).toContainText('24 шт')
  await page.getByRole('tab', { name: 'Обзор' }).click()
  // Средняя себестоимость 38,50; наценка (55 − 38,5) / 38,5 = 42,86 %
  await expect(page.getByText('42,86 %')).toBeVisible()

  await page.getByRole('tab', { name: 'Движения' }).click()
  await expect(page.getByRole('row', { name: /Приёмка/ })).toContainText('+24')
})
