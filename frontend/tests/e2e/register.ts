import { expect, test, type Page } from "@playwright/test";

export interface NewStore {
  store: string;
  name: string;
  login: string;
  password: string;
}

/** Nginx пропускает 5 регистраций с одного IP подряд и одну в минуту после этого (SECURITY.md, `POST /stores/register`). */
const RATE_LIMIT_PAUSE_MS = 61_000;

/**
 * Регистрирует магазин через форму. Спецификаций с регистрацией больше, чем запас лимита Nginx, поэтому на 429
 * тест ждёт следующего разрешённого запроса, а не обходит лимит: на полном стеке проверяется настоящий Nginx.
 */
export async function registerStore(page: Page, s: NewStore): Promise<void> {
  await page.goto("/register");
  await page.getByLabel("Название магазина").fill(s.store);
  await page.getByLabel("Ваше имя").fill(s.name);
  await page.getByLabel("Логин").fill(s.login);
  await page.getByLabel("Пароль", { exact: true }).fill(s.password);
  await page.getByLabel("Повтор пароля").fill(s.password);
  await page.getByRole("checkbox").check();
  for (let attempt = 0; attempt < 3; attempt++) {
    const response = page.waitForResponse(
      (r) =>
        r.url().endsWith("/api/v1/stores/register") &&
        r.request().method() === "POST",
    );
    await page.getByRole("button", { name: "Зарегистрировать" }).click();
    if ((await response).status() !== 429) {
      break;
    }
    test.info().setTimeout(test.info().timeout + RATE_LIMIT_PAUSE_MS);
    await page.waitForTimeout(RATE_LIMIT_PAUSE_MS);
  }
  await expect(page).toHaveURL(/\/dashboard$/);
}
