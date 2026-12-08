import type { ReactNode } from 'react'

interface Props {
  loading: boolean
  error: string | null
  onRetry: () => void
  children: ReactNode
}

export default function LoadState({ loading, error, onRetry, children }: Props) {
  if (loading) {
    return (
      <p role="status" className="load-state">
        Loading…
      </p>
    )
  }
  if (error) {
    return (
      <div role="alert" className="load-state">
        <p>Sorry, this could not be loaded right now. {error}</p>
        <button type="button" onClick={onRetry}>
          Retry
        </button>
      </div>
    )
  }
  return <>{children}</>
}
