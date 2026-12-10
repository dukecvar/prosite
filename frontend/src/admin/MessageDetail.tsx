import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiError, deleteMessage, fetchMessage, setMessageRead, type Message } from '../api/client'
import LoadState from '../components/LoadState'
import { useSession } from '../session/SessionContext'
import './admin.css'

type State =
  | { loading: true }
  | { loading: false; expired: true }
  | { loading: false; expired?: false; notFound: true }
  | { loading: false; expired?: false; notFound?: false; error: string }
  | { loading: false; expired?: false; notFound?: false; error: null; message: Message }

function Loaded({ id }: { id: number }) {
  const session = useSession()
  const navigate = useNavigate()
  const [state, setState] = useState<State>({ loading: true })
  const [attempt, setAttempt] = useState(0)
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setState({ loading: true })
    fetchMessage(id).then(
      (message) => {
        if (cancelled) return
        setState({ loading: false, error: null, message })
        if (!message.read) {
          setMessageRead(id, true).then(
            (updated) => {
              // The server state changed even if this view is gone, so the badge must catch up.
              if (!cancelled) setState({ loading: false, error: null, message: updated })
              void session.refreshUnread()
            },
            () => {
              // stays unread; the Mark as read button remains available
            },
          )
        }
      },
      (err: unknown) => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 401) {
          setState({ loading: false, expired: true })
          void session.refreshMe().catch(() => {})
        } else if (err instanceof ApiError && err.status === 404) {
          setState({ loading: false, notFound: true })
        } else {
          setState({ loading: false, error: err instanceof Error ? err.message : 'Request failed' })
        }
      },
    )
    return () => {
      cancelled = true
    }
  }, [id, attempt])

  const retry = useCallback(() => setAttempt((n) => n + 1), [])

  async function toggleRead(message: Message) {
    setBusy(true)
    setActionError(null)
    try {
      const updated = await setMessageRead(id, !message.read)
      setState({ loading: false, error: null, message: updated })
      void session.refreshUnread()
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Request failed')
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    setBusy(true)
    setActionError(null)
    try {
      await deleteMessage(id)
      void session.refreshUnread()
      navigate('/admin/messages')
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Request failed')
      setConfirming(false)
      setBusy(false)
    }
  }

  if (!state.loading && state.expired) {
    return (
      <main>
        <p role="alert">Your session has expired. Please log in again.</p>
      </main>
    )
  }
  if (!state.loading && state.notFound) {
    return (
      <main>
        <p>Message not found.</p>
        <Link to="/admin/messages">Back to messages</Link>
      </main>
    )
  }
  return (
    <main className="admin-message">
      <LoadState loading={state.loading} error={'error' in state ? state.error : null} onRetry={retry}>
        {'message' in state && (
          <>
            <p>
              <Link to="/admin/messages">Back to messages</Link>
            </p>
            <h1>{state.message.subject}</h1>
            <dl className="message-meta">
              <dt>From</dt>
              <dd>{state.message.fromName}</dd>
              <dt>Email</dt>
              <dd>
                <a href={`mailto:${encodeURIComponent(state.message.fromEmail)}`}>{state.message.fromEmail}</a>
              </dd>
              <dt>Received</dt>
              <dd>
                <time dateTime={state.message.createdAt}>{new Date(state.message.createdAt).toLocaleString()}</time>
              </dd>
            </dl>
            <p className="message-body" style={{ whiteSpace: 'pre-wrap' }}>{state.message.body}</p>
            {actionError && <p role="alert" className="field-error">{actionError}</p>}
            <div className="admin-actions">
              <button type="button" disabled={busy} onClick={() => void toggleRead(state.message)}>
                {state.message.read ? 'Mark as unread' : 'Mark as read'}
              </button>
              {confirming ? (
                <span role="group" aria-label="Confirm delete">
                  <span>Delete this message?</span>{' '}
                  <button type="button" disabled={busy} onClick={() => void remove()}>
                    Confirm
                  </button>{' '}
                  <button type="button" disabled={busy} onClick={() => setConfirming(false)}>
                    Cancel
                  </button>
                </span>
              ) : (
                <button type="button" disabled={busy} onClick={() => setConfirming(true)}>
                  Delete
                </button>
              )}
            </div>
          </>
        )}
      </LoadState>
    </main>
  )
}

export default function MessageDetail() {
  const { id = '' } = useParams()
  if (!/^\d+$/.test(id)) {
    return (
      <main>
        <p>Message not found.</p>
        <Link to="/admin/messages">Back to messages</Link>
      </main>
    )
  }
  return <Loaded key={id} id={Number(id)} />
}
