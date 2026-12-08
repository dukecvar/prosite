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
}

const LINKEDIN = 'https://www.linkedin.com/in/dukecvar/'
const GITHUB = 'https://github.com/dukecvar'

function build(
  projects: { slug: string; name: string; url: string | null }[],
  links: { label: string; url: string }[],
): NavItem[] {
  const urlFor = (label: string, fallback: string) => links.find((l) => l.label === label)?.url ?? fallback
  return [
    { label: 'About', to: '/about' },
    {
      label: 'Resume',
      children: [
        { label: 'Brief', to: '/resume/brief' },
        { label: 'Full', to: '/resume/full' },
      ],
    },
    {
      label: 'Projects',
      children: [
        { label: 'All projects', to: '/projects' },
        ...projects.map((p) =>
          p.url ? { label: p.name, href: p.url } : { label: p.name, to: `/projects/${p.slug}` },
        ),
      ],
    },
    {
      label: 'Contact',
      children: [
        { label: 'Contact details', to: '/contact' },
        { label: 'LinkedIn', href: urlFor('LinkedIn', LINKEDIN) },
        { label: 'GitHub', href: urlFor('GitHub', GITHUB) },
        { label: 'Email', disabled: true, note: 'Verify to view' },
      ],
    },
  ]
}

/** Nav built from live userinfo, so a project that gains a public URL links out automatically. */
export function buildNavItems(info: Pick<UserInfo, 'projects' | 'links'>): NavItem[] {
  return build(info.projects, info.links)
}

/** Static default matching the seeded data (BridgeSpeak.ai public, DinkyLink not yet). */
export const navItems: NavItem[] = build(
  [
    { slug: 'bridgespeak', name: 'BridgeSpeak.ai', url: 'https://bridgespeak.ai' },
    { slug: 'dinkylink', name: 'DinkyLink', url: null },
  ],
  [],
)
