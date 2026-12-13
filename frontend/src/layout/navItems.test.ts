import { buildNavItems, type NavItem } from './navItems'
import { info } from '../pages/testUtils'

const base = { loggedIn: false, loginEnabled: true, unread: 0, onLogout: () => {} }

function all(items: NavItem[]): NavItem[] {
  return items.flatMap((i) => [i, ...(i.children ? all(i.children) : [])])
}
const find = (items: NavItem[], label: string) => all(items).find((i) => i.label === label)

describe('buildNavItems', () => {
  it('logged out with login enabled shows Login only', () => {
    const items = buildNavItems(info, base)
    expect(find(items, 'Login')?.href).toBe('/api/auth/github/start')
    for (const l of ['Logout', 'Messages', 'Master resume']) expect(find(items, l)).toBeUndefined()
    expect(all(items).filter((i) => i.editTo)).toEqual([])
    expect(find(items, 'Message me')?.to).toBe('/contact/message')
  })

  it('hides Login when login is disabled', () => {
    expect(find(buildNavItems(info, { ...base, loginEnabled: false }), 'Login')).toBeUndefined()
  })

  it('logged in shows admin entries', () => {
    const onLogout = vi.fn()
    const items = buildNavItems(info, { ...base, loggedIn: true, unread: 3, onLogout })
    expect(find(items, 'Login')).toBeUndefined()
    find(items, 'Logout')!.onSelect!()
    expect(onLogout).toHaveBeenCalled()
    expect(find(items, 'Messages')).toMatchObject({ to: '/admin/messages', note: '(3)' })
    expect(find(items, 'Master resume')?.to).toBe('/admin/edit/master')
    expect(find(items, 'Brief')?.editTo).toBe('/admin/edit/brief')
    expect(find(items, 'Full')?.editTo).toBe('/admin/edit/full')
    expect(find(items, 'Projects')?.editTo).toBe('/admin/edit/projects')
    expect(find(items, 'Contact')?.editTo).toBe('/admin/edit/contact')
  })

  it('shows no unread note at zero', () => {
    const items = buildNavItems(info, { ...base, loggedIn: true })
    expect(find(items, 'Messages')?.note).toBeUndefined()
  })

  it('Email is a mailto link when contact exists, else disabled', () => {
    const withContact = buildNavItems({ ...info, contact: { email: 'd@x.io', phone: '1' } }, base)
    expect(find(withContact, 'Email')).toMatchObject({ href: 'mailto:d@x.io' })
    expect(find(withContact, 'Email')?.disabled).toBeFalsy()
    const without = buildNavItems(info, base)
    expect(find(without, 'Email')).toMatchObject({ disabled: true, note: 'Verify to view' })
  })
})
