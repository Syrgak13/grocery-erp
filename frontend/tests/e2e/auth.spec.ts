import { expect, test, type Page } from '@playwright/test'

// Полный сценарий Sprint 1 на настоящем backend: регистрация → сотрудник → вход сотрудника со
// сменой временного пароля → права ролей. Нужен работающий backend (см. playwright.config.ts).
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

const suffix = Date.now().toString(36)
const owner = { login: `owner-${suffix}`, password: 'Kassa-Tokmok-2026' }
const staff = { login: `kassir-${suffix}`, temporary: 'Vremennyi-77x', password: 'Smena-Kara-Balta-9' }

async function login(page: Page, loginName: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('Логин').fill(loginName)
  await page.getByLabel('Пароль', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Войти' }).click()
}

async function logout(page: Page) {
  await page.getByRole('button', { name: 'Меню профиля' }).click()
  await page.getByRole('menuitem', { name: 'Выйти', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Вход' })).toBeVisible()
}

test.describe.serial('Sprint 1 end to end', () => {
  test('owner registers a store and lands on the dashboard', async ({ page }) => {
    await page.goto('/register')
    await page.getByLabel('Название магазина').fill(`Береке ${suffix}`)
    await page.getByLabel('Ваше имя').fill('Айгуль Токтосунова')
    await page.getByLabel('Логин').fill(owner.login)
    await page.getByLabel('Пароль', { exact: true }).fill(owner.password)
    await page.getByLabel('Повтор пароля').fill(owner.password)
    await page.getByRole('checkbox').check()
    await page.getByRole('button', { name: 'Зарегистрировать' }).click()
    await expect(page).toHaveURL(/\/dashboard$/)
    await expect(page.getByRole('heading', { name: 'Начало работы' })).toBeVisible()
  })

  test('owner adds an employee and the session survives a reload', async ({ page }) => {
    await login(page, owner.login, owner.password)
    await expect(page).toHaveURL(/\/dashboard$/)
    await page.reload()
    await expect(page.getByRole('heading', { name: 'Начало работы' })).toBeVisible()

    await page.getByRole('link', { name: 'Сотрудники' }).click()
    await expect(page.getByText('1 из 10 учётных записей')).toBeVisible()
    await page.getByRole('button', { name: 'Добавить сотрудника' }).click()
    const sheet = page.getByRole('dialog')
    await sheet.getByLabel('Имя').fill('Бакыт Асанов')
    await sheet.getByLabel('Логин').fill(staff.login)
    await sheet.getByLabel('Временный пароль').fill(staff.temporary)
    await sheet.getByRole('button', { name: 'Создать' }).click()
    const handover = page.getByRole('dialog', { name: 'Передайте сотруднику' })
    await expect(handover).toContainText(staff.temporary)
    await handover.getByRole('button', { name: 'Готово' }).click()
    await expect(page.getByRole('row', { name: new RegExp(staff.login) })).toContainText('—')
    await logout(page)
  })

  test('employee changes the temporary password, then sees only staff sections', async ({ page }) => {
    await login(page, staff.login, staff.temporary)
    await expect(page).toHaveURL(/\/change-password$/)
    await page.getByLabel('Текущий (временный) пароль').fill(staff.temporary)
    await page.getByLabel('Новый пароль').fill(staff.password)
    await page.getByLabel('Повтор нового пароля').fill(staff.password)
    await page.getByRole('button', { name: 'Сменить пароль' }).click()
    await expect(page).toHaveURL(/\/pos$/)

    await expect(page.getByRole('link', { name: 'Сотрудники' })).toHaveCount(0)
    await page.goto('/staff')
    await expect(page.getByRole('heading', { name: 'Нет доступа к этому разделу' })).toBeVisible()

    await page.goto('/settings')
    await expect(page.getByText('Настройки меняет владелец магазина')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Сохранить' })).toHaveCount(0)
    await logout(page)
  })

  test('wrong password shows one message for any reason', async ({ page }) => {
    await login(page, staff.login, 'not-the-password')
    await expect(page.getByRole('alert')).toHaveText('Неверный логин или пароль.')
  })
})
