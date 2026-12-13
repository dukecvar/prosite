import { createContext, useContext } from 'react'
import type { Me } from '../api/client'

export interface Session {
  me: Me
  unread: number
  /** Silently refetch userinfo (no loading screen, no remount). */
  refreshInfo(): Promise<void>
  refreshMe(): Promise<void>
  refreshUnread(): Promise<void>
}

export const SessionContext = createContext<Session | null>(null)

export function useSession(): Session {
  const session = useContext(SessionContext)
  if (!session) throw new Error('useSession must be used inside a SessionContext.Provider')
  return session
}
