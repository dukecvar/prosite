import { useRef, useState } from 'react'
import { ApiError, sendMessage } from '../api/client'
import { useUserInfo } from '../layout/useUserInfo'
import { useSession } from '../session/SessionContext'

const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/

type Key = 'fromName' | 'fromEmail' | 'subject' | 'body'

const FIELDS: { key: Key; label: string; max: number }[] = [
  { key: 'fromName', label: 'Your name', max: 200 },
  { key: 'fromEmail', label: 'Your email', max: 254 },
  { key: 'subject', label: 'Subject', max: 200 },
  { key: 'body', label: 'Message', max: 5000 },
]

const EMPTY: Record<Key, string> = { fromName: '', fromEmail: '', subject: '', body: '' }

function validate(values: Record<Key, string>): Partial<Record<Key, string>> {
  const errors: Partial<Record<Key, string>> = {}
  for (const f of FIELDS) {
    const v = values[f.key].trim()
    if (!v) errors[f.key] = `${f.label} is required`
    else if (v.length > f.max) errors[f.key] = `${f.label} must be at most ${f.max} characters`
    else if (f.key === 'fromEmail' && !EMAIL_RE.test(v)) errors[f.key] = 'Enter a valid email address'
  }
  return errors
}

export default function MessageMe() {
  const info = useUserInfo()
  const session = useSession()
  const verified = info.contact != null || session.me.loggedIn
  const [values, setValues] = useState(EMPTY)
  const [errors, setErrors] = useState<Partial<Record<Key, string>>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [sending, setSending] = useState(false)
  const [sent, setSent] = useState(false)
  const refs = useRef<Partial<Record<Key, HTMLInputElement | HTMLTextAreaElement | null>>>({})

  if (sent) {
    return (
      <main>
        <h1>Message Me</h1>
        <p role="status">Your message has been sent</p>
      </main>
    )
  }

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!verified || sending) return
    setFormError(null)
    const found = validate(values)
    setErrors(found)
    const firstBad = FIELDS.find((f) => found[f.key])
    if (firstBad) {
      refs.current[firstBad.key]?.focus()
      return
    }
    setSending(true)
    try {
      await sendMessage({
        fromName: values.fromName.trim(),
        fromEmail: values.fromEmail.trim(),
        subject: values.subject.trim(),
        body: values.body.trim(),
      })
      setValues(EMPTY)
      setSent(true)
    } catch (err) {
      if (err instanceof ApiError && err.status === 422 && Object.keys(err.fields).length > 0) {
        const server: Partial<Record<Key, string>> = {}
        for (const f of FIELDS) if (err.fields[f.key]) server[f.key] = err.fields[f.key]
        setErrors(server)
        const bad = FIELDS.find((f) => server[f.key])
        if (bad) refs.current[bad.key]?.focus()
        else setFormError('Please check your message and try again.')
      } else if (err instanceof ApiError && err.status === 429) {
        setFormError('You have sent several messages recently. Please try again later.')
      } else if (err instanceof ApiError && err.status === 403 && err.code === 'captcha_required') {
        setFormError('Please verify again using the widget, then resend your message.')
      } else {
        setFormError('Something went wrong sending your message. Please try again.')
      }
    } finally {
      setSending(false)
    }
  }

  return (
    <main>
      <h1>Message Me</h1>
      {!verified && <p className="muted">Verify to send</p>}
      <form onSubmit={onSubmit} noValidate>
        {FIELDS.map((f) => {
          const id = `msg-${f.key}`
          const common = {
            id,
            value: values[f.key],
            disabled: !verified,
            'aria-invalid': errors[f.key] ? true : undefined,
            'aria-describedby': errors[f.key] ? `${id}-error` : undefined,
            onChange: (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setValues({ ...values, [f.key]: e.target.value }),
          }
          return (
            <div key={f.key}>
              <label htmlFor={id}>{f.label}</label>
              {f.key === 'body' ? (
                <textarea {...common} rows={8} ref={(el) => { refs.current[f.key] = el }} />
              ) : (
                <input {...common} type={f.key === 'fromEmail' ? 'email' : 'text'} ref={(el) => { refs.current[f.key] = el }} />
              )}
              {errors[f.key] && (
                <span id={`${id}-error`} className="field-error">
                  {errors[f.key]}
                </span>
              )}
            </div>
          )
        })}
        {formError && <p role="alert">{formError}</p>}
        <button type="submit" disabled={!verified || sending}>
          {sending ? 'Sending…' : 'Send'}
        </button>
      </form>
    </main>
  )
}
