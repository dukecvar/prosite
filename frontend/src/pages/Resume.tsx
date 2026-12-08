import { useCallback, useEffect, useState } from 'react'
import { fetchResume, type Resume as ResumeDto } from '../api/client'
import LoadState from '../components/LoadState'
import Markdown from '../components/Markdown'

type State = { loading: true } | { loading: false; error: string } | { loading: false; error: null; resume: ResumeDto }

function ResumeView({ type }: { type: 'brief' | 'full' }) {
  const [state, setState] = useState<State>({ loading: true })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let cancelled = false
    setState({ loading: true })
    fetchResume(type).then(
      (resume) => !cancelled && setState({ loading: false, error: null, resume }),
      (err: unknown) =>
        !cancelled &&
        setState({ loading: false, error: err instanceof Error ? err.message : 'Request failed' }),
    )
    return () => {
      cancelled = true
    }
  }, [type, attempt])

  const retry = useCallback(() => setAttempt((n) => n + 1), [])

  return (
    <main className="resume">
      <h1>{type === 'brief' ? 'Resume (brief)' : 'Resume (full)'}</h1>
      <button type="button" className="print-button" onClick={() => window.print()}>
        Print / PDF
      </button>
      <LoadState
        loading={state.loading}
        error={'error' in state ? state.error : null}
        onRetry={retry}
      >
        {'resume' in state && <Markdown source={state.resume.contentMd} />}
      </LoadState>
    </main>
  )
}

/** Keyed by type so switching brief <-> full remounts and refetches. */
export default function Resume({ type }: { type: 'brief' | 'full' }) {
  return <ResumeView key={type} type={type} />
}
