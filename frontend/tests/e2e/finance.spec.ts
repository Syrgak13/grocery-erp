import { expect, test } from '@playwright/test'

// Sprint 6 на настоящем backend: приёмка → продажа → расход → P&L и CSV (FR-151–FR-157, FR-161).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `fin-${suffix}`, password: 'Kassa-Naryn-2026' }

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('sale and expense appear in P&L with the management disclaimer', async ({ page }) => {
  await page.goto('/register')
  await page.getByLabel('Название магазина').fill(`Нарын ${suffix}`)
  await page.getByLabel('Ваше имя').fill('Нурлан Осмонов')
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
  await page.getByLabel(/^Количество/).fill('10')
  await page.getByLabel('Цена закупки').fill('38,5')
  if (await page.getByLabel('Годен до').count()) {
    await page.getByLabel('Годен до').fill(inDays(10))
  }
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  // Продажа 2 × 55,00 = 110,00; себестоимость 2 × 38,50 = 77,00
  await nav.getByRole('link', { name: 'Касса' }).click()
  await page.getByLabel('Штрихкод или название').fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByRole('button', { name: 'Увеличить: Кефир 1 л' }).click()
  await expect(page.getByTestId('pos-total')).toContainText('110,00')
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  await page.keyboard.press('F9')
  await page.getByRole('dialog').getByLabel('Получено, сом').fill('110')
  await page.getByRole('dialog').getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Продажа проведена')).toBeVisible()

  // Расход 30,00
  await nav.getByRole('link', { name: 'Расходы' }).click()
  await page.getByRole('button', { name: 'Добавить расход' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Категория').selectOption({ label: 'Транспорт' })
  await dialog.getByLabel('Сумма, сом').fill('30')
  await dialog.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByTestId('expenses-total')).toContainText('30,00')

  // P&L: 110,00 − 77,00 − 30,00 = 3,00
  await nav.getByRole('link', { name: 'Отчёты' }).click()
  await expect(page.getByText('Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью')).toBeVisible()
  await expect(page.getByTestId('report-totals')).toContainText('110,00')
  await page.getByRole('tab', { name: 'P&L' }).click()
  await expect(page.getByTestId('pnl-gross-profit')).toContainText('33,00')
  await expect(page.getByTestId('pnl-operating-profit')).toContainText('3,00')

  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Скачать CSV' }).click()
  const file = await download
  expect(file.suggestedFilename()).toMatch(/^pnl_\d{4}-\d{2}-\d{2}_\d{4}-\d{2}-\d{2}\.csv$/)

  await nav.getByRole('link', { name: 'Панель' }).click()
  await expect(page.getByTestId('dash-revenue-today')).toContainText('110,00')
})
