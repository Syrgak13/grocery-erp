import { expect, test } from '@playwright/test'

test('opens on the login page in Russian', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Вход' })).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'ru')
})

test('unknown route shows 404 page', async ({ page }) => {
  await page.goto('/catalog/unknown')
  await expect(page.getByRole('heading', { name: 'Страница не найдена' })).toBeVisible()
})
