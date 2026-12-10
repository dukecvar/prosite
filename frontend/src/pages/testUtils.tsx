import { render } from '@testing-library/react'
import { MemoryRouter, Outlet, Route, Routes } from 'react-router-dom'
import type { UserInfo } from '../api/client'
import { SessionContext, type Session } from '../session/SessionContext'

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

export const loggedOutSession: Session = {
  me: { loggedIn: false, loginEnabled: true },
  unread: 0,
  refreshInfo: async () => {},
  refreshMe: async () => {},
  refreshUnread: async () => {},
}

/** Renders a page as a child of a route that supplies userinfo via outlet context. */
export function renderPage(element: React.ReactElement, path: string, routePath = path, session: Session = loggedOutSession, userInfo: UserInfo = info) {
  return render(
    <SessionContext.Provider value={session}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<Outlet context={userInfo} />}>
            <Route path={routePath} element={element} />
          </Route>
        </Routes>
      </MemoryRouter>
    </SessionContext.Provider>,
  )
}
