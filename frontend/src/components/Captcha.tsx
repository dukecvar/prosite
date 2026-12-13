import { useEffect, useRef, useState } from 'react'
import { verifyCaptcha } from '../api/client'

const SCRIPT_SRC = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'

interface TurnstileApi {
  render: (container: HTMLElement, options: { sitekey: string; callback: (token: string) => void }) => string
  reset: (widgetId: string) => void
  remove: (widgetId: string) => void
}

declare global {
  interface Window {
    turnstile?: TurnstileApi
  }
}

/** Resolves with the Turnstile API, loading the shared script element once. */
function loadTurnstile(): Promise<TurnstileApi> {
  if (window.turnstile) return Promise.resolve(window.turnstile)
  let script = document.querySelector<HTMLScriptElement>(`script[src="${SCRIPT_SRC}"]`)
  if (!script) {
    script = document.createElement('script')
    script.src = SCRIPT_SRC
    script.async = true
    document.head.appendChild(script)
  }
  const el = script
  if (el.dataset.settled === 'loaded') return Promise.reject(new Error('turnstile missing'))
  return new Promise((resolve, reject) => {
    el.addEventListener(
      'load',
      () => {
        el.dataset.settled = 'loaded'
        if (window.turnstile) resolve(window.turnstile)
        else reject(new Error('turnstile missing'))
      },
      { once: true },
    )
    el.addEventListener(
      'error',
      () => {
        el.remove() // allow a later mount to add a fresh element
        reject(new Error('turnstile script failed to load'))
      },
      { once: true },
    )
  })
}

export default function Captcha({ siteKey, verified, onVerified }: { siteKey: string | null; verified: boolean; onVerified: () => void }) {
  const container = useRef<HTMLDivElement>(null)
  const onVerifiedRef = useRef(onVerified)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    onVerifiedRef.current = onVerified
  })

  useEffect(() => {
    if (verified || !siteKey) return
    setError(null)
    let cancelled = false
    let widgetId: string | null = null
    let api: TurnstileApi | null = null
    loadTurnstile().then(
      (t) => {
        if (cancelled || !container.current) return
        api = t
        widgetId = t.render(container.current, {
          sitekey: siteKey,
          callback: (token) => {
            if (cancelled) return
            setError(null)
            verifyCaptcha(token).then(
              () => {
                if (!cancelled) onVerifiedRef.current()
              },
              () => {
                if (cancelled) return
                setError('Verification failed. Please try again.')
                if (widgetId !== null) t.reset(widgetId)
              },
            )
          },
        })
      },
      () => {
        if (!cancelled) setError('Verification is unavailable right now.')
      },
    )
    return () => {
      cancelled = true
      if (api && widgetId !== null) api.remove(widgetId)
      widgetId = null
    }
  }, [siteKey, verified])

  if (verified) return <p className="captcha-verified">Verified</p>
  if (!siteKey) return null
  return (
    <div className="captcha">
      <div ref={container} />
      {error && <p role="alert">{error}</p>}
    </div>
  )
}
