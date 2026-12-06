import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { vi } from 'vitest'
import App from '../App'
import { ThemeProvider } from '../theme/ThemeProvider'
import { info } from './testUtils'

it('unknown route renders NotFound', async () => {
  vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify(info), { status: 200 }))
  render(
    <ThemeProvider>
      <MemoryRouter initialEntries={['/definitely/not/here']}>
        <App />
      </MemoryRouter>
    </ThemeProvider>,
  )
  expect(await screen.findByRole('heading', { level: 1, name: /not found/i })).toBeInTheDocument()
})
