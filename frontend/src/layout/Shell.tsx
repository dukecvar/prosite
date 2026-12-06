import { useCallback, useEffect, useState } from 'react'
import { Outlet, useLocation } from 'react-router-dom'
import { fetchUserInfo, type UserInfo } from '../api/client'
import SidePanel from './SidePanel'
import './layout.css'

type State =
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'ready'; info: UserInfo }

export default function Shell() {
  const [state, setState] = useState<State>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const location = useLocation()

  useEffect(() => {
    let cancelled = false
    setState({ status: 'loading' })
    fetchUserInfo().then(
      (info) => !cancelled && setState({ status: 'ready', info }),
      (err: unknown) =>
        !cancelled &&
        setState({ status: 'error', message: err instanceof Error ? err.message : 'Request failed' }),
    )
    return () => {
      cancelled = true
    }
  }, [attempt])

  // Close the drawer whenever the route changes.
  useEffect(() => {
    setDrawerOpen(false)
  }, [location.pathname])

  useEffect(() => {
    if (!drawerOpen) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setDrawerOpen(false)
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [drawerOpen])

  const retry = useCallback(() => setAttempt((n) => n + 1), [])

  if (state.status === 'loading') {
    return (
      <main className="shell-status" role="status">
        Loading…
      </main>
    )
  }
  if (state.status === 'error') {
    return (
      <main className="shell-status" role="alert">
        <p>Could not load the site: {state.message}</p>
        <button type="button" onClick={retry}>
          Retry
        </button>
      </main>
    )
  }

  return (
    <div className="shell">
      <header className="topbar">
        <button
          type="button"
          className="hamburger"
          aria-label="Menu"
          aria-expanded={drawerOpen}
          aria-controls="side-panel"
          onClick={() => setDrawerOpen((o) => !o)}
        >
          <span aria-hidden="true">☰</span>
        </button>
        <span className="topbar-name">{state.info.name}</span>
      </header>
      <SidePanel info={state.info} open={drawerOpen} />
      {drawerOpen && <div className="scrim" onClick={() => setDrawerOpen(false)} aria-hidden="true" />}
      <div className="content">
        <Outlet />
      </div>
    </div>
  )
}
