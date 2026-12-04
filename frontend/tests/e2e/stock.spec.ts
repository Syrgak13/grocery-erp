import { expect, test } from '@playwright/test'

// Sprint 4 на настоящем backend: приёмка 24 → списание 2 (порча) → инвентаризация, факт 20 → остаток 20.
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `stock-${suffix}`, password: 'Kassa-Talas-2026' }

function inDays(days: number): string {
  const date = new Date(Date.now() + days * 86_400_000)
  return date.toISOString().slice(0, 10)
}

test('receipt, write-off and stock count change stock through documents', async ({ page }) => {
  await page.goto('/register')
  await page.getByLabel('Название магазина').fill(`Береке ${suffix}`)
  await page.getByLabel('Ваше имя').fill('Айгуль Токтосунова')
  await page.getByLabel('Логин').fill(owner.login)
  await page.getByLabel('Пароль', { exact: true }).fill(owner.password)
  await page.getByLabel('Повтор пароля').fill(owner.password)
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Зарегистрировать' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.getByText('Стоимость склада')).toBeVisible()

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

  // Списание 2 шт по причине «Порча»: стоимость по средней 38,50 → 77,00
  await nav.getByRole('link', { name: 'Списания' }).click()
  await page.getByRole('link', { name: 'Новое списание' }).click()
  await page.getByLabel('Товар').fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByLabel('Партия').selectOption({ index: 1 })
  await page.getByLabel('Количество').fill('2')
  await page.getByLabel('Причина').selectOption({ label: 'Порча' })
  await page.getByRole('button', { name: 'Добавить строку' }).click()
  await page.getByRole('button', { name: 'Провести списание' }).click()
  await expect(page.getByText('77,00').first()).toBeVisible()

  // Инвентаризация: учёт 22, факт 20 → недостача 2 по FEFO
  await nav.getByRole('link', { name: 'Инвентаризация' }).click()
  await page.getByRole('button', { name: 'Новая инвентаризация' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByText('Выбранные товары').click()
  await dialog.getByRole('searchbox', { name: 'Товары' }).fill('кефир')
  await dialog.getByRole('button', { name: /Кефир 1 л/ }).click()
  await dialog.getByRole('button', { name: 'Создать' }).click()
  await page.getByLabel('Факт: Кефир 1 л').fill('20')
  await page.getByLabel('Причина: Кефир 1 л').selectOption({ label: 'Недостача' })
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Проведена')).toBeVisible()

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Кефир 1 л' }).click()
  await page.getByRole('tab', { name: 'Движения' }).click()
  await expect(page.getByRole('row', { name: /Списание/ }).first()).toContainText(/[-−]2/)
  await page.getByRole('tab', { name: 'Партии' }).click()
  await expect(page.getByRole('row', { name: /№ 1/ })).toContainText('20 шт')
})
