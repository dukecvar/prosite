import { render } from '@testing-library/react'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router-dom'
import type { UserInfo } from '../api/client'

export const info: UserInfo = {
  name: 'Duke Cvar',
  titles: ['Title One'],
  location: 'Fort Collins, Colorado',
  bioMd: 'Bio **bold** text',
  summaryMd: 'Summary text',
  projects: [
    { slug: 'bridgespeak', name: 'BridgeSpeak.ai', url: 'https://bridgespeak.ai', description: 'Speech tool' },
    { slug: 'dinkylink', name: 'DinkyLink', url: null, description: 'Link tool' },
  ],
  links: [
    { label: 'LinkedIn', url: 'https://www.linkedin.com/in/dukecvar/' },
    { label: 'GitHub', url: 'https://github.com/dukecvar' },
  ],
}

/** Renders a page as a child of a route that supplies userinfo via outlet context. */
export function renderPage(element: React.ReactElement, path: string, routePath = path) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<Outlet context={info} />}>
          <Route path={routePath} element={element} />
        </Route>
      </Routes>
    </MemoryRouter>,
  )
}
