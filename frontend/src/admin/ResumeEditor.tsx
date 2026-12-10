import { useState } from 'react'
import { ApiError, type UserInfoUpdate } from '../api/client'
import Markdown from '../components/Markdown'
import { useSession } from '../session/SessionContext'
import './admin.css'

type ResumeType = 'master' | 'brief' | 'full'

const KEYS = { master: 'masterResumeMd', brief: 'briefResumeMd', full: 'fullResumeMd' } as const
const LABELS = { master: 'Master resume', brief: 'Brief resume', full: 'Full resume' } as const

interface Props {
  type: ResumeType
  initial: string
  onSave: (update: UserInfoUpdate) => Promise<void>
}

export default function ResumeEditor({ type, initial, onSave }: Props) {
  const session = useSession()
  const key = KEYS[type]
  const [value, setValue] = useState(initial)
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (saving) return
    setSaving(true)
    setSaved(false)
    setFieldError(null)
    setFormError(null)
    try {
      await onSave({ [key]: value })
      setSaved(true)
      await session.refreshInfo()
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        setFormError('Your session has expired. Please log in again.')
        void session.refreshMe().catch(() => {})
      } else if (err instanceof ApiError && err.status === 422 && Object.keys(err.fields).length > 0) {
        setFieldError(err.fields[key] ?? null)
        setFormError(err.fields._ ?? (err.fields[key] ? null : 'Please check your input and try again.'))
      } else {
        setFormError('Your changes could not be saved. Please try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  const id = `edit-${key}`
  return (
    <main className="admin-edit admin-resume">
      <h1>{`Edit ${LABELS[type].toLowerCase()}`}</h1>
      <form onSubmit={submit} noValidate>
        <p className="admin-hint">
          Use {'{{email}}'} and {'{{phone}}'} for contact details. Do not type your literal email or phone; the save will be rejected.
        </p>
        <div className="admin-resume-panes">
          <div className="admin-field">
            <label htmlFor={id}>{LABELS[type]} (Markdown)</label>
            <textarea
              id={id}
              value={value}
              rows={24}
              aria-invalid={fieldError ? true : undefined}
              aria-describedby={fieldError ? `${id}-error` : undefined}
              onChange={(ev) => {
                setValue(ev.target.value)
                setSaved(false)
              }}
            />
            {fieldError && (
              <span id={`${id}-error`} className="field-error">
                {fieldError}
              </span>
            )}
          </div>
          <section aria-label="Preview" className="admin-preview">
            <h2>Preview</h2>
            <div data-testid="resume-preview">
              <Markdown source={value} />
            </div>
          </section>
        </div>
        {formError && <p role="alert">{formError}</p>}
        <div className="admin-actions">
          <button type="submit" disabled={saving}>
            {saving ? 'Saving…' : 'Save'}
          </button>
          {saved && <span role="status">Saved</span>}
        </div>
      </form>
    </main>
  )
}
