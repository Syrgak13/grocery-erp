import { render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { describe, expect, it } from 'vitest'
import { routes } from '@/app/routes'

function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  return render(<RouterProvider router={router} />)
}

describe('routes', () => {
  it('shows the honest start page in Russian without demo figures', () => {
    renderAt('/')
    expect(screen.getByRole('heading', { name: 'Система готовится к работе' })).toBeInTheDocument()
    expect(screen.getByText(/Вход для владельца и сотрудников появится/)).toBeInTheDocument()
    expect(document.body.textContent).not.toMatch(/\d+[\s\u00a0]?сом/)
  })

  it('shows a 404 page with a link home for unknown paths', () => {
    renderAt('/no-such-page')
    expect(screen.getByRole('heading', { name: 'Страница не найдена' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'На главную' })).toHaveAttribute('href', '/')
  })

  it('sets the document language to Russian', () => {
    expect(document.documentElement.lang).toBe('ru')
  })
})
