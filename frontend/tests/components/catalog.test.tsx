import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, category, me, problem, product, productPage, session, staffProduct } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()
const staff = me({ id: 2, login: 'bakyt', role: 'STAFF' })
const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
  http.get(`${API}/categories`, () => HttpResponse.json([category(), category({ id: 6, parentId: 5, name: 'Кефир' })])),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('P03 product list', () => {
  it('FR-025: owner sees cost columns; a dash until the first receipt', async () => {
    server.use(http.get(`${API}/products`, () => HttpResponse.json(productPage([product()]))))
    renderApp('/catalog/products')
    const table = await screen.findByRole('table')
    expect(within(table).getByRole('columnheader', { name: 'Себестоимость' })).toBeInTheDocument()
    const row = within(table).getByRole('row', { name: /Кефир 1 л/ })
    expect(row).toHaveTextContent('Код 1')
    expect(row).toHaveTextContent('95,00')
    expect(screen.getByRole('link', { name: 'Добавить товар' })).toBeInTheDocument()
  })

  it('FR-025: staff gets no cost columns and cannot add products', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))),
      http.get(`${API}/products`, () => HttpResponse.json(productPage([staffProduct()]))),
    )
    renderApp('/catalog/products')
    const table = await screen.findByRole('table')
    expect(within(table).queryByRole('columnheader', { name: 'Себестоимость' })).not.toBeInTheDocument()
    expect(within(table).queryByRole('columnheader', { name: 'Наценка' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Добавить товар' })).not.toBeInTheDocument()
  })

  it('FR-024, FR-038: search and category filter go to the server', async () => {
    const requests: URLSearchParams[] = []
    server.use(
      http.get(`${API}/products`, ({ request }) => {
        requests.push(new URL(request.url).searchParams)
        return HttpResponse.json(productPage([]))
      }),
    )
    renderApp('/catalog/products?categoryId=5')
    expect(await screen.findByText('Ничего не найдено.')).toBeInTheDocument()
    expect(requests[0]?.get('categoryId')).toBe('5')
    expect(requests[0]?.get('active')).toBe('true')
    await userEvent.setup().type(screen.getByLabelText('Поиск'), 'мед')
    await vi.waitFor(() => expect(requests.at(-1)?.get('q')).toBe('мед'))
  })
})

describe('P03b product form', () => {
  it('validates the price on the client before sending', async () => {
    renderApp('/catalog/products/new')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Название'), 'Хлеб')
    await user.type(screen.getByLabelText('Розничная цена, сом'), '0')
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))
    expect(await screen.findByText(/Цена — число больше 0/)).toBeInTheDocument()
  })

  it('FR-034: shows a duplicate barcode on its field with the other product name', async () => {
    let sent: unknown = null
    server.use(
      http.post(`${API}/products`, async ({ request }) => {
        sent = await request.json()
        return HttpResponse.json(
          problem(409, 'BARCODE_DUPLICATE', {
            errors: [{ field: 'barcodes[0]', code: 'BARCODE_DUPLICATE', params: { productName: 'Кефир 1 л' } }],
          }),
          { status: 409 },
        )
      }),
    )
    renderApp('/catalog/products/new')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Название'), 'Кефир 2,5%')
    await user.selectOptions(screen.getByLabelText(/Категория/), 'Молочные / Кефир')
    await user.type(screen.getByLabelText('Розничная цена, сом'), '99,5')
    await user.click(screen.getByRole('button', { name: 'Добавить штрихкод' }))
    await user.type(screen.getByLabelText('Штрихкод 1'), '4870001234560')
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))

    expect(await screen.findByText('Этот штрихкод уже у товара «Кефир 1 л».')).toBeInTheDocument()
    expect(sent).toEqual({
      name: 'Кефир 2,5%',
      categoryId: 6,
      unit: 'PCS',
      retailPrice: '99.50',
      trackExpiry: true,
      barcodes: ['4870001234560'],
    })
  })

  it('FR-030: the unit cannot be changed after the first movement', async () => {
    server.use(http.get(`${API}/products/101`, () => HttpResponse.json(product({ unitLocked: true }))))
    renderApp('/catalog/products/101/edit')
    expect(await screen.findByLabelText('Единица')).toBeDisabled()
    expect(screen.getByText('Единицу нельзя изменить: по товару уже есть движения')).toBeInTheDocument()
    expect(screen.getByText(/Новая цена применится к следующим продажам/)).toBeInTheDocument()
  })

  it('sends the version and shows a version conflict', async () => {
    let sent: Record<string, unknown> = {}
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ version: 3 }))),
      http.put(`${API}/products/101`, async ({ request }) => {
        sent = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(problem(409, 'VERSION_CONFLICT'), { status: 409 })
      }),
    )
    renderApp('/catalog/products/101/edit')
    const user = userEvent.setup()
    const price = await screen.findByLabelText('Розничная цена, сом')
    await user.clear(price)
    await user.type(price, '100')
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))
    expect(await screen.findByText(/Кто-то изменил эти данные раньше вас/)).toBeInTheDocument()
    expect(sent).toMatchObject({ retailPrice: '100.00', version: 3, unit: 'PCS', shelfLifeDays: 7 })
  })

  it('FR-022: edit form keeps the category when categories load after the product', async () => {
    let sent: Record<string, unknown> = {}
    let releaseCategories = () => {}
    const categoriesLoaded = new Promise<void>((resolve) => (releaseCategories = resolve))
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ category: { id: 6, name: 'Кефир' } }))),
      http.get(`${API}/categories`, async () => {
        await categoriesLoaded
        return HttpResponse.json([category(), category({ id: 6, parentId: 5, name: 'Кефир' })])
      }),
      http.put(`${API}/products/101`, async ({ request }) => {
        sent = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(product({ category: { id: 6, name: 'Кефир' } }))
      }),
    )
    renderApp('/catalog/products/101/edit')
    const select = await screen.findByLabelText(/Категория/)
    releaseCategories()
    expect(await screen.findByRole('option', { name: 'Молочные / Кефир' })).toBeInTheDocument()
    expect(select).toHaveDisplayValue('Молочные / Кефир')
    await userEvent.setup().click(screen.getByRole('button', { name: 'Сохранить' }))
    await vi.waitFor(() => expect(sent).toMatchObject({ categoryId: 6 }))
  })

  it('staff opening the form gets the forbidden state', async () => {
    server.use(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))))
    renderApp('/catalog/products/new')
    expect(await screen.findByText('Нет доступа к этому разделу')).toBeInTheDocument()
  })
})

describe('P03a product card', () => {
  it('adds a barcode and shows checksum errors from the server', async () => {
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ barcodes: [] }))),
      http.post(`${API}/products/101/barcodes`, () =>
        HttpResponse.json(problem(400, 'BARCODE_CHECKSUM', { errors: [{ field: 'barcode', code: 'BARCODE_CHECKSUM' }] }), {
          status: 400,
        }),
      ),
    )
    renderApp('/catalog/products/101')
    const user = userEvent.setup()
    expect(await screen.findByText('Штрихкодов нет')).toBeInTheDocument()
    expect(screen.getAllByText('Появится после первой приёмки')).toHaveLength(3)
    await user.type(screen.getByLabelText('Новый штрихкод'), '4870001234565')
    await user.click(screen.getByRole('button', { name: 'Добавить' }))
    expect(await screen.findByText('Неверная контрольная цифра штрихкода. Проверьте код.')).toBeInTheDocument()
  })

  it('FR-029: owner sees the price history tab', async () => {
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product())),
      http.get(`${API}/products/101/price-history`, () =>
        HttpResponse.json([
          { oldPrice: '90.00', newPrice: '95.00', changedBy: 1, changedAt: '2026-12-03T04:00:00Z' },
          { oldPrice: null, newPrice: '90.00', changedBy: 1, changedAt: '2026-12-01T04:00:00Z' },
        ]),
      ),
    )
    renderApp('/catalog/products/101?tab=prices')
    const table = await screen.findByRole('table')
    expect(within(table).getAllByRole('row')).toHaveLength(3)
    expect(within(table).getByText('Начальная цена')).toBeInTheDocument()
  })
})

describe('P04 categories', () => {
  it('shows a taken name on the name field', async () => {
    server.use(
      http.post(`${API}/categories`, () =>
        HttpResponse.json(problem(409, 'CATEGORY_NAME_TAKEN', { errors: [{ field: 'name', code: 'CATEGORY_NAME_TAKEN' }] }), {
          status: 409,
        }),
      ),
    )
    renderApp('/catalog/categories')
    const user = userEvent.setup()
    expect(await screen.findByRole('row', { name: /Кефир/ })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Добавить подкатегорию в «Кефир»' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Добавить подкатегорию в «Молочные»' }))
    const dialog = await screen.findByRole('dialog', { name: 'Новая подкатегория в «Молочные»' })
    await user.type(within(dialog).getByLabelText('Название'), 'Кефир')
    await user.click(within(dialog).getByRole('button', { name: 'Сохранить' }))
    expect(await within(dialog).findByText('Категория с таким названием уже есть на этом уровне.')).toBeInTheDocument()
  })
})
