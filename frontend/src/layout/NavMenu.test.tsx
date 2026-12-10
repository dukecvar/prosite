import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import NavMenu from './NavMenu'
import { navItems, type NavItem } from './navItems'
import { vi } from 'vitest'

function setup() {
  return render(
    <MemoryRouter>
      <NavMenu items={navItems} />
    </MemoryRouter>,
  )
}

describe('NavMenu', () => {
  it('shows only top-level items until hovered, then reveals children', async () => {
    setup()
    expect(screen.getByRole('button', { name: 'Projects' })).toBeInTheDocument()
    expect(screen.queryByText('BridgeSpeak.ai')).not.toBeInTheDocument()
    await userEvent.hover(screen.getByRole('button', { name: 'Projects' }))
    expect(screen.getByText('BridgeSpeak.ai')).toBeInTheDocument()
  })

  it('children also expand on keyboard focus and on tap (aria-expanded toggles)', async () => {
    setup()
    const resume = screen.getByRole('button', { name: 'Resume' })
    expect(resume).toHaveAttribute('aria-expanded', 'false')
    await userEvent.tab() // About link
    await userEvent.tab() // Resume button
    expect(resume).toHaveFocus()
    expect(resume).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByRole('link', { name: 'Brief' })).toBeInTheDocument()

    const contact = screen.getByRole('button', { name: 'Contact' })
    await userEvent.click(contact)
    expect(contact).toHaveAttribute('aria-expanded', 'true')
    await userEvent.click(contact)
    expect(contact).toHaveAttribute('aria-expanded', 'false')
  })

  it('nav contains no Dynamic Resume', async () => {
    setup()
    for (const b of screen.getAllByRole('button')) await userEvent.click(b)
    const text = document.body.textContent ?? ''
    expect(text).not.toMatch(/dynamic resume/i)
  })

  it('external links open with rel=noopener and null-url projects link internally', async () => {
    setup()
    await userEvent.click(screen.getByRole('button', { name: 'Projects' }))
    const bridge = screen.getByRole('link', { name: 'BridgeSpeak.ai' })
    expect(bridge).toHaveAttribute('href', 'https://bridgespeak.ai')
    expect(bridge).toHaveAttribute('target', '_blank')
    expect(bridge.getAttribute('rel')).toContain('noopener')
    expect(screen.getByRole('link', { name: 'DinkyLink' })).toHaveAttribute('href', '/projects/dinkylink')
    expect(screen.getByRole('link', { name: 'DinkyLink' })).not.toHaveAttribute('target')

    await userEvent.click(screen.getByRole('button', { name: 'Contact' }))
    const gh = screen.getByRole('link', { name: 'GitHub' })
    expect(gh).toHaveAttribute('target', '_blank')
    expect(gh.getAttribute('rel')).toContain('noopener')
    const email = screen.getByText('Verify to view')
    expect(email.closest('a')).toBeNull()
    expect(within(email.parentElement!).queryByRole('link')).toBeNull()
    expect(document.body.textContent).not.toContain('@')
  })

  it('Projects and Contact each start with an internal link to their index page', async () => {
    setup()
    await userEvent.click(screen.getByRole('button', { name: 'Projects' }))
    const all = screen.getByRole('link', { name: 'All projects' })
    expect(all).toHaveAttribute('href', '/projects')
    expect(all).not.toHaveAttribute('target')
    expect(screen.getAllByRole('link').map((l) => l.textContent).slice(1, 4)).toEqual([
      'All projects',
      'BridgeSpeak.ai',
      'DinkyLink',
    ])
    await userEvent.click(screen.getByRole('button', { name: 'Contact' }))
    const details = screen.getByRole('link', { name: 'Contact details' })
    expect(details).toHaveAttribute('href', '/contact')
    expect(details).not.toHaveAttribute('target')
  })

  it('renders an edit link next to an item and keeps the menu behaviour', async () => {
    const items: NavItem[] = [
      { label: 'Projects', editTo: '/admin/edit/projects', children: [{ label: 'Brief', to: '/b', editTo: '/admin/edit/brief' }] },
    ]
    render(
      <MemoryRouter>
        <NavMenu items={items} />
      </MemoryRouter>,
    )
    expect(screen.getByRole('link', { name: 'Edit Projects' })).toHaveAttribute('href', '/admin/edit/projects')
    await userEvent.click(screen.getByRole('button', { name: 'Projects' }))
    expect(screen.getByRole('link', { name: 'Edit Brief' })).toHaveAttribute('href', '/admin/edit/brief')
  })

  it('an onSelect item renders a button that calls it', async () => {
    const onSelect = vi.fn()
    render(
      <MemoryRouter>
        <NavMenu items={[{ label: 'Logout', onSelect }]} />
      </MemoryRouter>,
    )
    await userEvent.click(screen.getByRole('button', { name: 'Logout' }))
    expect(onSelect).toHaveBeenCalledTimes(1)
  })

  it('mailto links and plain internal anchors have no target', () => {
    render(
      <MemoryRouter>
        <NavMenu items={[{ label: 'Email', href: 'mailto:a@b.c' }, { label: 'Login', href: '/api/auth/github/start' }]} />
      </MemoryRouter>,
    )
    expect(screen.getByRole('link', { name: 'Email' })).not.toHaveAttribute('target')
    const login = screen.getByRole('link', { name: 'Login' })
    expect(login).toHaveAttribute('href', '/api/auth/github/start')
    expect(login).not.toHaveAttribute('target')
  })
})
