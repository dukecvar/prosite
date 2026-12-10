import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError, fetchMessages, type Message } from '../api/client'
import LoadState from '../components/LoadState'
import { useSession } from '../session/SessionContext'
import './admin.css'

type State =
  | { loading: true }
  | { loading: false; expired: true }
  | { loading: false; expired?: false; error: string }
  | { loading: false; expired?: false; error: null; messages: Message[] }

export default function MessagesPage() {
  const session = useSession()
  const [state, setState] = useState<State>({ loading: true })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let cancelled = false
    setState({ loading: true })
    fetchMessages().then(
      (list) => !cancelled && setState({ loading: false, error: null, messages: list.messages }),
      (err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 401) {
          setState({ loading: false, expired: true })
          void session.refreshMe().catch(() => {})
        } else {
          setState({ loading: false, error: err instanceof Error ? err.message : 'Request failed' })
        }
      },
    )
    return () => {
      cancelled = true
    }
  }, [attempt])

  const retry = useCallback(() => setAttempt((n) => n + 1), [])

  if (!state.loading && state.expired) {
    return (
      <main>
        <p role="alert">Your session has expired. Please log in again.</p>
      </main>
    )
  }
  return (
    <main className="admin-messages">
      <h1>Messages</h1>
      <LoadState loading={state.loading} error={'error' in state ? state.error : null} onRetry={retry}>
        {'messages' in state &&
          (state.messages.length === 0 ? (
            <p>No messages yet.</p>
          ) : (
            <ul className="message-list">
              {state.messages.map((m) => (
                <li key={m.id} className={m.read ? undefined : 'unread'}>
                  <Link to={`/admin/messages/${m.id}`}>
                    {!m.read && <span className="visually-hidden">Unread</span>}
                    <span className="message-from">{m.fromName}</span>
                    <span className="message-subject">{m.subject}</span>
                    <time dateTime={m.createdAt}>{new Date(m.createdAt).toLocaleString()}</time>
                  </Link>
                </li>
              ))}
            </ul>
          ))}
      </LoadState>
    </main>
  )
}
