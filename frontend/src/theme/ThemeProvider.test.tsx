import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider, useTheme } from './ThemeProvider'

function Probe() {
  const { theme, toggle } = useTheme()
  return <button onClick={toggle}>theme:{theme}</button>
}

function mockPrefersDark(dark: boolean) {
  window.matchMedia = vi.fn().mockImplementation((query: string) => ({
    matches: dark && query === '(prefers-color-scheme: dark)',
    media: query,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })) as unknown as typeof window.matchMedia
}

afterEach(() => vi.restoreAllMocks())

describe('ThemeProvider', () => {
  it('defaults to dark when the OS prefers dark and nothing is stored', () => {
    mockPrefersDark(true)
    render(<ThemeProvider><Probe /></ThemeProvider>)
    expect(screen.getByRole('button')).toHaveTextContent('theme:dark')
    expect(document.documentElement.dataset.theme).toBe('dark')
  })

  it('defaults to light when the OS prefers light', () => {
    mockPrefersDark(false)
    render(<ThemeProvider><Probe /></ThemeProvider>)
    expect(document.documentElement.dataset.theme).toBe('light')
  })

  it('toggle flips theme, sets data-theme, and persists', async () => {
    mockPrefersDark(true)
    render(<ThemeProvider><Probe /></ThemeProvider>)
    await userEvent.click(screen.getByRole('button'))
    expect(screen.getByRole('button')).toHaveTextContent('theme:light')
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(localStorage.getItem('theme')).toBe('light')
  })

  it('stored value wins over OS preference', () => {
    mockPrefersDark(true)
    localStorage.setItem('theme', 'light')
    render(<ThemeProvider><Probe /></ThemeProvider>)
    expect(screen.getByRole('button')).toHaveTextContent('theme:light')
    expect(document.documentElement.dataset.theme).toBe('light')
  })

  it('does not throw when localStorage.getItem and setItem throw', async () => {
    mockPrefersDark(true)
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('denied')
    })
    render(<ThemeProvider><Probe /></ThemeProvider>)
    expect(screen.getByRole('button')).toHaveTextContent('theme:dark')
    await userEvent.click(screen.getByRole('button'))
    expect(screen.getByRole('button')).toHaveTextContent('theme:light')
    expect(document.documentElement.dataset.theme).toBe('light')
  })
})
