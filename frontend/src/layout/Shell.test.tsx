import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { vi } from 'vitest'
import { ThemeProvider } from '../theme/ThemeProvider'
import Shell from './Shell'
import { useSession } from '../session/SessionContext'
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

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

interface Opts {
  me?: unknown | 'fail'
  info?: () => unknown
  unread?: number
}

function mockFetch(ok: boolean | Opts = true) {
  const o: Opts = typeof ok === 'object' ? ok : {}
  const infoOk = typeof ok === 'boolean' ? ok : true
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
    const url = String(input)
    if (url === '/api/auth/me') {
      return o.me === 'fail'
        ? json({ error: 'internal', message: 'boom' }, 500)
        : json(o.me ?? { loggedIn: false, loginEnabled: true })
    }
    if (url === '/api/messages') return json({ messages: [], unread: o.unread ?? 0 })
    return infoOk
      ? json(o.info ? o.info() : info)
      : json({ error: 'internal', message: 'boom' }, 500)
  })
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

  it('fetches userinfo and me once each when logged out', async () => {
    const spy = mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    expect(spy.mock.calls.map((c) => String(c[0])).sort()).toEqual(['/api/auth/me', '/api/userinfo'])
  })

  it('logged out shows Login and no edit links', async () => {
    mockFetch()
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    expect(screen.getByRole('link', { name: 'Login' })).toHaveAttribute('href', '/api/auth/github/start')
    expect(screen.queryByRole('button', { name: 'Logout' })).toBeNull()
    expect(screen.queryByRole('link', { name: /^Edit / })).toBeNull()
  })

  it('logged in shows Logout, edit links and the unread count', async () => {
    mockFetch({ me: { loggedIn: true, loginEnabled: true }, unread: 2 })
    renderShell()
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    expect(screen.getByRole('button', { name: 'Logout' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Edit name' })).toHaveAttribute('href', '/admin/edit/name')
    expect(screen.getByRole('link', { name: 'Edit titles' })).toHaveAttribute('href', '/admin/edit/titles')
    expect(screen.getByRole('link', { name: 'Edit location' })).toHaveAttribute('href', '/admin/edit/location')
    expect(await screen.findByRole('link', { name: /Messages/ })).toHaveTextContent('(2)')
    expect(screen.queryByRole('link', { name: 'Login' })).toBeNull()
  })

  it('logout calls the api, refreshes and goes to /about', async () => {
    let loggedIn = true
    const spy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url === '/api/auth/logout') {
        loggedIn = false
        return new Response(null, { status: 204 })
      }
      if (url === '/api/auth/me') return json({ loggedIn, loginEnabled: true })
      if (url === '/api/messages') return json({ messages: [], unread: 0 })
      void init
      return json(info)
    })
    renderShell('/who')
    await userEvent.click(await screen.findByRole('button', { name: 'Logout' }))
    expect(await screen.findByText('about page')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Logout' })).toBeNull())
    expect(spy.mock.calls.some((c) => c[0] === '/api/auth/logout' && c[1]?.method === 'POST')).toBe(true)
  })

  it('a failed logout is not an unhandled rejection and still refreshes and navigates', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url === '/api/auth/logout') return new Response('boom', { status: 500 })
      if (url === '/api/auth/me') return json({ loggedIn: true, loginEnabled: true })
      if (url === '/api/messages') return json({ messages: [], unread: 0 })
      return json(info)
    })
    renderShell('/who')
    await userEvent.click(await screen.findByRole('button', { name: 'Logout' }))
    expect(await screen.findByText('about page')).toBeInTheDocument()
    expect(spy.mock.calls.filter((c) => c[0] === '/api/auth/me').length).toBeGreaterThan(1)
  })

  it('renders the site when /api/auth/me fails', async () => {
    mockFetch({ me: 'fail' })
    renderShell()
    expect(await screen.findByRole('heading', { name: 'Duke Cvar' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'About' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Logout' })).toBeNull()
  })

  it('refreshInfo refetches silently without the loading screen', async () => {
    let name = 'Duke Cvar'
    mockFetch({ info: () => ({ ...info, name }) })
    function Refresher() {
      const s = useSession()
      return <button onClick={() => void s.refreshInfo()}>refresh</button>
    }
    render(
      <ThemeProvider>
        <MemoryRouter>
          <Routes>
            <Route element={<Shell />}>
              <Route index element={<Refresher />} />
            </Route>
          </Routes>
        </MemoryRouter>
      </ThemeProvider>,
    )
    await screen.findByRole('heading', { name: 'Duke Cvar' })
    const btn = screen.getByRole('button', { name: 'refresh' })
    name = 'New Name'
    await userEvent.click(btn)
    expect(screen.queryByRole('status')).toBeNull()
    expect(await screen.findByRole('heading', { name: 'New Name' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'refresh' })).toBe(btn) // not remounted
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
