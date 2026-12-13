import type { UserInfo } from '../api/client'

export interface NavItem {
  label: string
  to?: string
  href?: string
  children?: NavItem[]
  /** Rendered as inert text (never a link). */
  disabled?: boolean
  /** Small secondary text shown after the label. */
  note?: string
  /** Sibling "(edit)" link (admin only). */
  editTo?: string
  /** Renders a button instead of a link. */
  onSelect?: () => void
}

export interface NavContext {
  loggedIn: boolean
  loginEnabled: boolean
  unread: number
  onLogout: () => void
}

const LINKEDIN = 'https://www.linkedin.com/in/dukecvar/'
const GITHUB = 'https://github.com/dukecvar'

type NavInfo = Pick<UserInfo, 'projects' | 'links' | 'contact'>

/** Nav built from live userinfo, so a project that gains a public URL links out automatically. */
export function buildNavItems(info: NavInfo, nav: NavContext): NavItem[] {
  const urlFor = (label: string, fallback: string) =>
    info.links.find((l) => l.label === label)?.url ?? fallback
  const edit = (path: string) => (nav.loggedIn ? { editTo: `/admin/edit/${path}` } : {})
  const items: NavItem[] = [
    { label: 'About', to: '/about' },
    {
      label: 'Resume',
      children: [
        { label: 'Brief', to: '/resume/brief', ...edit('brief') },
        { label: 'Full', to: '/resume/full', ...edit('full') },
        ...(nav.loggedIn ? [{ label: 'Master resume', to: '/admin/edit/master' }] : []),
      ],
    },
    {
      label: 'Projects',
      ...edit('projects'),
      children: [
        { label: 'All projects', to: '/projects' },
        ...info.projects.map((p) =>
          p.url ? { label: p.name, href: p.url } : { label: p.name, to: `/projects/${p.slug}` },
        ),
      ],
    },
    {
      label: 'Contact',
      ...edit('contact'),
      children: [
        { label: 'Contact details', to: '/contact' },
        { label: 'Message me', to: '/contact/message' },
        { label: 'LinkedIn', href: urlFor('LinkedIn', LINKEDIN) },
        { label: 'GitHub', href: urlFor('GitHub', GITHUB) },
        info.contact
          ? { label: 'Email', href: `mailto:${info.contact.email}` }
          : { label: 'Email', disabled: true, note: 'Verify to view' },
      ],
    },
  ]
  if (!nav.loggedIn && nav.loginEnabled) items.push({ label: 'Login', href: '/api/auth/github/start' })
  if (nav.loggedIn) {
    items.push({
      label: 'Messages',
      to: '/admin/messages',
      ...(nav.unread > 0 ? { note: `(${nav.unread})` } : {}),
    })
    items.push({ label: 'Logout', onSelect: nav.onLogout })
  }
  return items
}

/** Static logged-out default matching the seeded data (BridgeSpeak.ai public, DinkyLink not yet). */
export const navItems: NavItem[] = buildNavItems(
  {
    projects: [
      { slug: 'bridgespeak', name: 'BridgeSpeak.ai', url: 'https://bridgespeak.ai', description: '' },
      { slug: 'dinkylink', name: 'DinkyLink', url: null, description: '' },
    ],
    links: [],
  },
  { loggedIn: false, loginEnabled: false, unread: 0, onLogout: () => {} },
)
