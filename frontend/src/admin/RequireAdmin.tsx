import type { ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { useSession } from '../session/SessionContext'

/**
 * Convenience redirect for logged-out visitors. The server enforces access; the shell
 * only renders routes once the session has loaded, so there is no admin UI flash.
 */
export default function RequireAdmin({ children }: { children: ReactNode }) {
  const session = useSession()
  if (!session.me.loggedIn) return <Navigate to="/about" replace />
  return <>{children}</>
}
