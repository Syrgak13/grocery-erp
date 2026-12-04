import { expect, test } from '@playwright/test'

// Sprint 2 на настоящем backend: категория → товар со штрихкодом → поиск по штрихкоду и по названию с «ё».
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `catalog-${suffix}`, password: 'Kassa-Naryn-2026' }

test('owner creates a product and finds it by barcode', async ({ page }) => {
  await page.goto('/register')
  await page.getByLabel('Название магазина').fill(`Ак-Жол ${suffix}`)
  await page.getByLabel('Ваше имя').fill('Нурлан Осмонов')
  await page.getByLabel('Логин').fill(owner.login)
  await page.getByLabel('Пароль', { exact: true }).fill(owner.password)
  await page.getByLabel('Повтор пароля').fill(owner.password)
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Зарегистрировать' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)

  await page.getByRole('navigation').getByRole('link', { name: 'Категории' }).click()
  await page.getByRole('button', { name: 'Добавить категорию' }).click()
  await page.getByRole('dialog').getByLabel('Название').fill('Бакалея')
  await page.getByRole('dialog').getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('row', { name: /Бакалея/ })).toBeVisible()

  await page.getByRole('navigation').getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Мёд горный')
  await page.getByLabel(/Категория/).selectOption({ label: 'Бакалея' })
  await page.getByLabel('Розничная цена, сом').fill('450,5')
  await page.getByRole('button', { name: 'Добавить штрихкод' }).click()
  await page.getByLabel('Штрихкод 1', { exact: true }).fill('4870001234560')
  await page.getByRole('button', { name: 'Сохранить' }).click()

  await expect(page.getByRole('heading', { name: 'Мёд горный' })).toBeVisible()
  await expect(page.getByText('450,50')).toBeVisible()
  await expect(page.getByText('4870001234560')).toBeVisible()

  await page.getByRole('link', { name: 'К товарам' }).click()
  await page.getByLabel('Поиск').fill('4870001234560')
  await expect(page.getByRole('link', { name: 'Мёд горный' }).first()).toBeVisible()
  await page.getByLabel('Поиск').fill('МЕД')
  await expect(page.getByRole('link', { name: 'Мёд горный' }).first()).toBeVisible()
  await page.getByLabel('Поиск').fill('нет такого')
  await expect(page.getByText('Ничего не найдено.')).toBeVisible()
})
