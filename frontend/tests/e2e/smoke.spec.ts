import { expect, test } from '@playwright/test'

test('start page renders in Russian', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Система готовится к работе' })).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'ru')
})

test('unknown route shows 404 page and leads home', async ({ page }) => {
  await page.goto('/catalog/unknown')
  await expect(page.getByRole('heading', { name: 'Страница не найдена' })).toBeVisible()
  await page.getByRole('link', { name: 'На главную' }).click()
  await expect(page).toHaveURL('/')
})
