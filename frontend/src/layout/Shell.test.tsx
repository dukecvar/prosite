import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { vi } from 'vitest'
import { ThemeProvider } from '../theme/ThemeProvider'
import Shell from './Shell'
import { useUserInfo } from './useUserInfo'

const info = {
  name: 'Duke Cvar',
  titles: ['Title One', 'Title Two'],
  location: 'Fort Collins, Colorado',
  bioMd: 'b',
  summaryMd: 's',
  projects: [
    { slug: 'bridgespeak', name: 'BridgeSpeak.ai', url: 'https://bridgespeak.ai', description: 'd' },
    { slug: 'dinkylink', name: 'DinkyLink', url: null, description: 'd' },
  ],
  links: [
    { label: 'LinkedIn', url: 'https://www.linkedin.com/in/dukecvar/' },
    { label: 'GitHub', url: 'https://github.com/dukecvar' },
  ],
}

function mockFetch(ok = true) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async () =>
    ok
      ? new Response(JSON.stringify(info), { status: 200, headers: { 'Content-Type': 'application/json' } })
      : new Response(JSON.stringify({ error: 'internal', message: 'boom' }), { status: 500 }),
  )
}

function Who() {
  return <p>who: {useUserInfo().name}</p>
}

function renderShell(path = '/') {
  return render(
    <ThemeProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<Shell />}>
            <Route index element={<p>home page</p>} />
            <Route path="who" element={<Who />} />
            <Route path="about" element={<p>about page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </ThemeProvider>,
  )
}

afterEach(() => vi.restoreAllMocks())

describe('Shell', () => {
  it('shows name titles and location from userinfo', async () => {
    mockFetch()
    renderShell()
    expect(await screen.findByRole('heading', { name: 'Duke Cvar' })).toBeInTheDocument()
    expect(screen.getByText('Title One')).toBeInTheDocument()
    expect(screen.getByText('Title Two')).toBeInTheDocument()
    expect(screen.getByText('Fort Collins, Colorado')).toBeInTheDocument()
    expect(screen.getByText('home page')).toBeInTheDocument()
    expect(screen.getByTestId('captcha-slot')).toBeEmptyDOMElement()
    expect(screen.getByRole('button', { name: /theme/i })).toBeInTheDocument()
  })

  it('shows an error with Retry when userinfo fails, and recovers', async () => {
    const spy = mockFetch(false)
    renderShell()
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    spy.mockRestore()
    mockFetch(true)
    await userEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByRole('heading', { name: 'Duke Cvar' })).toBeInTheDocument()
  })

  it('fetches userinfo once', async () => {
    const spy = mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    expect(spy).toHaveBeenCalledTimes(1)
  })

  it('hamburger opens and closes the drawer on narrow viewports', async () => {
    mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    const burger = screen.getByRole('button', { name: /menu/i })
    const panel = screen.getByRole('complementary')
    expect(burger).toHaveAttribute('aria-expanded', 'false')
    expect(panel).not.toHaveClass('open')
    await userEvent.click(burger)
    expect(burger).toHaveAttribute('aria-expanded', 'true')
    expect(panel).toHaveClass('open')
    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(panel).not.toHaveClass('open'))
    await userEvent.click(burger)
    await userEvent.click(burger)
    expect(panel).not.toHaveClass('open')
  })

  it('closes the drawer on route change', async () => {
    mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    await userEvent.click(screen.getByRole('button', { name: /menu/i }))
    expect(screen.getByRole('complementary')).toHaveClass('open')
    await userEvent.click(screen.getByRole('link', { name: 'About' }))
    expect(screen.getByRole('complementary')).not.toHaveClass('open')
  })

  it('returns focus to the hamburger on Escape and opens focus on the first nav item', async () => {
    mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    const burger = screen.getByRole('button', { name: /menu/i })
    await userEvent.click(burger)
    expect(screen.getByRole('link', { name: 'About' })).toHaveFocus()
    await userEvent.keyboard('{Escape}')
    expect(burger).toHaveFocus()
  })

  it('returns focus to the hamburger after a route change and on scrim click', async () => {
    mockFetch()
    const { container } = renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    const burger = screen.getByRole('button', { name: /menu/i })
    await userEvent.click(burger)
    await userEvent.click(screen.getByRole('link', { name: 'About' }))
    expect(burger).toHaveFocus()
    await userEvent.click(burger)
    await userEvent.click(container.querySelector('.scrim')!)
    expect(burger).toHaveFocus()
  })

  it('makes the content inert while the drawer is open', async () => {
    mockFetch()
    const { container } = renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    const content = container.querySelector('.content')!
    expect(content).not.toHaveAttribute('inert')
    await userEvent.click(screen.getByRole('button', { name: /menu/i }))
    expect(content).toHaveAttribute('inert')
    await userEvent.keyboard('{Escape}')
    expect(content).not.toHaveAttribute('inert')
  })

  it('hands userinfo to child routes via useUserInfo', async () => {
    mockFetch()
    renderShell('/who')
    expect(await screen.findByText('who: Duke Cvar')).toBeInTheDocument()
  })

  it('closes the drawer without moving focus when the viewport widens to desktop', async () => {
    mockFetch()
    const listeners: ((e: { matches: boolean }) => void)[] = []
    const original = window.matchMedia
    window.matchMedia = vi.fn().mockImplementation(() => ({
      matches: false,
      addEventListener: (_: string, l: (e: { matches: boolean }) => void) => listeners.push(l),
      removeEventListener: () => {},
    })) as unknown as typeof window.matchMedia
    try {
      const { container } = renderShell()
      await screen.findByRole('heading', { name: 'Duke Cvar' })
      const burger = screen.getByRole('button', { name: /menu/i })
      await userEvent.click(burger)
      const content = container.querySelector('.content')!
      expect(content).toHaveAttribute('inert')
      expect(burger).not.toHaveFocus()
      act(() => listeners.forEach((l) => l({ matches: true })))
      expect(content).not.toHaveAttribute('inert')
      expect(screen.getByRole('complementary')).not.toHaveClass('open')
      expect(burger).toHaveAttribute('aria-expanded', 'false')
      expect(burger).not.toHaveFocus()
    } finally {
      window.matchMedia = original
    }
  })
})
