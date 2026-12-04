import { expect, test } from '@playwright/test'

// Sprint 7 на настоящем backend: продажа → возврат годным и браком → остаток и P&L (FR-111–FR-118).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `ret-${suffix}`, password: 'Kassa-Naryn-2026' }

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('sale → saleable and damaged returns → stock and P&L', async ({ page }) => {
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

  // Продажа 3 × 55,00 = 165,00; себестоимость 3 × 38,50 = 115,50
  await nav.getByRole('link', { name: 'Касса' }).click()
  await page.getByLabel('Штрихкод или название').fill('кефир')
  await page.getByRole('button', { name: /Кефир 1 л/ }).click()
  await page.getByRole('button', { name: 'Увеличить: Кефир 1 л' }).click()
  await page.getByRole('button', { name: 'Увеличить: Кефир 1 л' }).click()
  await expect(page.getByTestId('pos-total')).toContainText('165,00')
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  await page.keyboard.press('F9')
  await page.getByRole('dialog').getByLabel('Получено, сом').fill('165')
  await page.getByRole('dialog').getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByText('Продажа проведена')).toBeVisible()


  // Возврат 1 шт годным: по номеру чека
  await nav.getByRole('link', { name: 'Возвраты' }).click()
  await page.getByLabel('Номер чека').fill('1')
  await page.getByRole('button', { name: 'Найти' }).click()
  await expect(page.getByRole('heading', { name: 'Возврат по чеку № 1' })).toBeVisible()
  await page.getByRole('checkbox', { name: 'Кефир 1 л' }).check()
  await page.getByLabel('Количество: Кефир 1 л').fill('1')
  await expect(page.getByTestId('return-total')).toContainText('55,00')
  await page.getByRole('button', { name: 'Оформить возврат' }).click()
  await expect(page.getByRole('heading', { name: 'Возврат № 1' })).toBeVisible()

  // Возврат 1 шт браком: сразу списание RETURN_DAMAGED
  await nav.getByRole('link', { name: 'Возвраты' }).click()
  await page.getByLabel('Номер чека').fill('1')
  await page.getByRole('button', { name: 'Найти' }).click()
  await page.getByRole('checkbox', { name: 'Кефир 1 л' }).check()
  await page.getByLabel('Количество: Кефир 1 л').fill('1')
  await page.getByText('Повреждён').click()
  await page.getByRole('button', { name: 'Оформить возврат' }).click()
  await expect(page.getByRole('heading', { name: 'Возврат № 2' })).toBeVisible()
  await expect(page.getByText('Брак списан документом № 1')).toBeVisible()
  await page.getByRole('button', { name: 'Квитанция' }).click()
  await expect(page.locator('#print-receipt')).toContainText('Не является фискальным документом')

  // Остаток: 10 − 3 + 1 (годен) + 1 − 1 (брак) = 8
  await nav.getByRole('link', { name: 'Товары' }).click()
  await expect(page.getByRole('row', { name: /Кефир 1 л/ })).toContainText('8 шт')

  // P&L: выручка 165,00 − возвраты 110,00 = 55,00; себестоимость 115,50 − 77,00 = 38,50; прибыль 16,50;
  // потери — брак 38,50 → операционная прибыль −22,00
  await nav.getByRole('link', { name: 'Отчёты' }).click()
  await page.getByRole('tab', { name: 'P&L' }).click()
  await expect(page.getByTestId('pnl-gross-profit')).toContainText('16,50')
  await expect(page.getByTestId('pnl-operating-profit')).toContainText('22,00')

  await nav.getByRole('link', { name: 'Панель' }).click()
  await expect(page.getByTestId('dash-returns-today')).toContainText('110,00')
})
