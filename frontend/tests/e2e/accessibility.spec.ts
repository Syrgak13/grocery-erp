import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { registerStore } from './register'

// NFR-080 (WCAG 2.1 AA) на основных сценариях: вход, касса, приёмка, сроки. axe проверяет контраст, подписи
// полей, роли и имена элементов; клавиатура проверяется отдельно — вход и продажа без мыши.
test.skip(!process.env.E2E_FULL_STACK, 'нужен backend: E2E_FULL_STACK=1')

// Тесты файла идут по порядку в одном процессе: владелец из первого теста нужен третьему
test.describe.configure({ mode: 'serial' })

const suffix = Date.now().toString(36)
const owner = { login: `a11y-${suffix}`, password: 'Kassa-Naryn-2026' }

async function expectNoViolations(page: Page, screen: string): Promise<void> {
  const result = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  const found = result.violations.map((v) => `${v.id} (${v.impact}): ${v.nodes.map((n) => `${n.target.join(' ')} ${n.html.slice(0, 160)} ${n.failureSummary ?? ''}`).join(' | ')}`)
  expect(found, `нарушения WCAG на экране «${screen}»`).toEqual([])
}

function inDays(days: number): string {
  return new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10)
}

test('login, POS, receipt and expiry screens have no WCAG 2.1 AA violations; sale works from the keyboard', async ({ page }) => {
  test.setTimeout(180_000)
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: 'Вход' })).toBeVisible()
  await expectNoViolations(page, 'Вход')

  await registerStore(page, { store: `Нарын ${suffix}`, name: 'Бакыт Осмонов', login: owner.login, password: owner.password })
  await expectNoViolations(page, 'Панель')

  const nav = page.getByRole('navigation')
  await nav.getByRole('link', { name: 'Поставщики' }).click()
  await page.getByRole('button', { name: 'Добавить поставщика' }).click()
  await page.getByRole('dialog').getByLabel(/^Название/).fill('ОсОО Нарын Сут')
  await page.getByRole('dialog').getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('row', { name: /Нарын Сут/ })).toBeVisible()

  await nav.getByRole('link', { name: 'Товары' }).click()
  await page.getByRole('link', { name: 'Добавить товар' }).click()
  await page.getByLabel('Название').fill('Айран 1 л')
  await page.getByLabel('Розничная цена, сом').fill('60')
  await page.getByRole('button', { name: 'Сохранить' }).click()
  await expect(page.getByRole('heading', { name: 'Айран 1 л' })).toBeVisible()

  // Приёмка: форма с заполненной строкой и подсказками
  await nav.getByRole('link', { name: 'Приёмка' }).click()
  await page.getByRole('link', { name: 'Новая приёмка' }).click()
  await page.getByLabel(/^Поставщик/).selectOption({ label: 'ОсОО Нарын Сут' })
  await page.getByLabel('Добавить товар').fill('айран')
  await page.getByRole('button', { name: /Айран 1 л/ }).click()
  await page.getByLabel(/^Количество/).fill('12')
  await page.getByLabel('Цена закупки').fill('42')
  if (await page.getByLabel('Годен до').count()) {
    await page.getByLabel('Годен до').fill(inDays(2))
  }
  await expectNoViolations(page, 'Приёмка')
  await page.getByRole('button', { name: 'Провести' }).click()
  await expect(page.getByRole('heading', { name: 'Приёмка № 1' })).toBeVisible()

  // Касса без мыши: поиск, Enter добавляет товар, F9 — оплата, Enter — провести
  await nav.getByRole('link', { name: 'Касса' }).click()
  const scanner = page.getByLabel('Штрихкод или название')
  await expect(scanner).toBeFocused()
  await scanner.fill('айран')
  await expect(page.getByRole('button', { name: /Айран 1 л/ })).toBeVisible()
  await page.keyboard.press('ArrowDown')
  await page.keyboard.press('Enter')
  await expect(page.getByTestId('pos-total')).toContainText('60,00')
  await expectNoViolations(page, 'Касса')
  // F9 открывает оплату только после ответа сервера с итогом (canPay); до этого клавиша игнорируется.
  // Ждём, как кассир, активную кнопку «Оплата», иначе тест изредка нажимал F9 раньше ответа.
  await expect(page.getByRole('button', { name: /Оплата/ })).toBeEnabled()
  await page.keyboard.press('F9')
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByLabel('Получено, сом')).toBeFocused()
  await page.keyboard.type('100')
  await expectNoViolations(page, 'Оплата')
  await page.keyboard.press('Enter')
  await expect(page.getByText('Продажа проведена')).toBeVisible()

  // Сроки: партия со сроком через 2 дня попадает в группу риска
  await nav.getByRole('link', { name: 'Сроки' }).click()
  await expect(page.getByText('Айран 1 л').first()).toBeVisible()
  await expectNoViolations(page, 'Сроки')
})

test('login form is usable from the keyboard in a logical order', async ({ page }) => {
  await page.goto('/login')
  const login = page.getByLabel('Логин')
  await login.focus()
  await expect(login).toBeFocused()
  // NFR-081: ошибка показана текстом рядом с полем, не только цветом рамки
  await page.keyboard.press('Enter')
  await expect(page.getByText('Обязательное поле').first()).toBeVisible()
  await expect(login).toHaveAttribute('aria-invalid', 'true')
  // Фокус остаётся на первом поле с ошибкой
  await expect(login).toBeFocused()
  // Запомнить элемент поля до ввода: при падении видно, заменено ли поле или ушёл фокус (разбор падения в CI)
  await page.evaluate('window.__loginField = document.activeElement')
  await page.keyboard.type(owner.login)
  const active = await page.evaluate<string>(
    '(() => { const a = document.activeElement, f = window.__loginField; return "фокус: " + (a ? a.tagName + " name=" + a.getAttribute("name") : "нет") + "; поле то же: " + (a === f) + "; старое поле в DOM: " + (f ? f.isConnected : "нет") + "; значение старого: " + (f ? f.value : "") + "; путь: " + location.pathname })()',
  )
  await expect(login, `фокус после ввода: ${active}`).toHaveValue(owner.login)
  await page.keyboard.press('Tab')
  await expect(page.getByRole('textbox', { name: 'Пароль' })).toBeFocused()
  // Видимый фокус: у поля есть контур или тень при фокусе с клавиатуры
  // Код страницы строкой: tsconfig e2e собирается без библиотеки DOM
  const focusRing = await page.evaluate<string>(
    '(() => { const s = getComputedStyle(document.activeElement); return s.outlineStyle + " " + s.boxShadow })()',
  )
  expect(focusRing).not.toBe('none none')
  await page.keyboard.type('wrong-password')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('alert')).toBeVisible()
})

// NFR-043: касса на ноутбуке 1366 × 768 и планшете 1024 × 768 без горизонтальной прокрутки; на сенсорном экране
// кнопки и поля кассы не меньше 44 × 44 px
test('POS fits 1366×768 and a 1024×768 touch tablet; touch targets are at least 44 px', async ({ browser }) => {
  for (const [width, height, touch] of [[1366, 768, false], [1024, 768, true]] as const) {
    const context = await browser.newContext({ viewport: { width, height }, hasTouch: touch })
    const page = await context.newPage()
    await page.goto('/login')
    await page.getByLabel('Логин').fill(owner.login)
    await page.getByRole('textbox', { name: 'Пароль' }).fill(owner.password)
    await page.getByRole('button', { name: 'Войти' }).click()
    await expect(page).toHaveURL(/\/dashboard$/)
    await page.goto('/pos')
    await page.getByLabel('Штрихкод или название').fill('айран')
    await page.getByRole('button', { name: /Айран 1 л/ }).click()
    await expect(page.getByTestId('pos-total')).toContainText('60,00')
    const overflow = await page.evaluate<number>('document.documentElement.scrollWidth - document.documentElement.clientWidth')
    expect(overflow, `${width}×${height}`).toBeLessThanOrEqual(0)
    if (touch) {
      const small = await page.evaluate<string[]>(`Array.from(document.querySelectorAll('main button, main input, main select, main a'))
        .filter((el) => el.getClientRects().length > 0)
        .map((el) => { const r = el.getBoundingClientRect(); return { el, w: r.width, h: r.height } })
        .filter((x) => x.w < 44 || x.h < 44)
        .map((x) => (x.el.getAttribute('aria-label') || x.el.textContent || x.el.tagName).trim().slice(0, 40) + ' ' + Math.round(x.w) + '×' + Math.round(x.h))`)
      expect(small, 'сенсорные цели меньше 44 px').toEqual([])
    }
    await context.close()
  }
})
