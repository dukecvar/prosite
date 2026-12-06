import { useCallback, useEffect, useRef, useState } from 'react'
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
  const burgerRef = useRef<HTMLButtonElement>(null)
  const wasOpen = useRef(false)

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

  // Focus management: into the drawer on open, back to the hamburger on close
  // (the closed panel is visibility:hidden, which would otherwise drop focus to body).
  useEffect(() => {
    if (drawerOpen) {
      document.querySelector<HTMLElement>('#side-panel nav a, #side-panel nav button')?.focus()
    } else if (wasOpen.current) {
      burgerRef.current?.focus()
    }
    wasOpen.current = drawerOpen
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
          ref={burgerRef}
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
      {/* inert keeps the content out of the tab order and a11y tree while the drawer is open */}
      <div className="content" {...(drawerOpen ? { inert: '' } : {})}>
        <Outlet context={state.info} />
      </div>
    </div>
  )
}
