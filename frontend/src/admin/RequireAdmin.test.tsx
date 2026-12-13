import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { expect, it } from 'vitest'
import { SessionContext, type Session } from '../session/SessionContext'
import { loggedOutSession } from '../pages/testUtils'
import RequireAdmin from './RequireAdmin'

function renderAt(session: Session) {
  return render(
    <SessionContext.Provider value={session}>
      <MemoryRouter initialEntries={['/admin/x']}>
        <Routes>
          <Route path="/admin/x" element={<RequireAdmin><p>secret</p></RequireAdmin>} />
          <Route path="/about" element={<p>about page</p>} />
        </Routes>
      </MemoryRouter>
    </SessionContext.Provider>,
  )
}

it('renders children when logged in', () => {
  renderAt({ ...loggedOutSession, me: { loggedIn: true, loginEnabled: true } })
  expect(screen.getByText('secret')).toBeInTheDocument()
})

it('redirects to /about when logged out', () => {
  renderAt(loggedOutSession)
  expect(screen.queryByText('secret')).not.toBeInTheDocument()
  expect(screen.getByText('about page')).toBeInTheDocument()
})
