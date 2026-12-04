import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { API, problem } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const server = setupServer(http.post(`${API}/auth/refresh`, () => HttpResponse.json(problem(401, 'AUTH_REFRESH_INVALID'), { status: 401 })))

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

describe('routes', () => {
  it('sends an anonymous visitor to the login page and remembers where they were going', async () => {
    const { router } = renderApp('/staff')
    expect(await screen.findByRole('heading', { name: 'Вход' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(router.state.location.search).toBe('?next=%2Fstaff')
    expect(document.body.textContent).not.toMatch(/\d+[\s\u00a0]?сом/)
  })

  it('shows a 404 page with a link home for unknown paths', async () => {
    renderApp('/no-such-page')
    expect(await screen.findByRole('heading', { name: 'Страница не найдена' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'На главную' })).toHaveAttribute('href', '/')
  })

  it('sets the document language to Russian', () => {
    expect(document.documentElement.lang).toBe('ru')
  })
})
