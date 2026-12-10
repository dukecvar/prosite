import { useState } from 'react'
import { ApiError } from '../api/client'
import { useSession } from '../session/SessionContext'
import './admin.css'

export interface FieldDef {
  key: string
  label: string
  kind: 'text' | 'lines'
}

interface Props {
  title: string
  fields: FieldDef[]
  initial: Record<string, string>
  onSave: (values: Record<string, string>) => Promise<void>
}

export default function FieldsEditor({ title, fields, initial, onSave }: Props) {
  const session = useSession()
  const [values, setValues] = useState(initial)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (saving) return
    setSaving(true)
    setSaved(false)
    setErrors({})
    setFormError(null)
    try {
      await onSave(values)
      setSaved(true)
      await session.refreshInfo()
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        setFormError('Your session has expired. Please log in again.')
        void session.refreshMe().catch(() => {})
      } else if (err instanceof ApiError && err.status === 422 && Object.keys(err.fields).length > 0) {
        const { _: general, ...perField } = err.fields
        setErrors(perField)
        setFormError(general ?? (fields.some((f) => perField[f.key]) ? null : 'Please check your input and try again.'))
      } else {
        setFormError('Your changes could not be saved. Please try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  return (
    <main className="admin-edit">
      <h1>{title}</h1>
      <form onSubmit={submit} noValidate>
        {fields.map((f) => {
          const id = `edit-${f.key}`
          const common = {
            id,
            value: values[f.key] ?? '',
            'aria-invalid': errors[f.key] ? true : undefined,
            'aria-describedby': errors[f.key] ? `${id}-error` : undefined,
            onChange: (ev: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
              setValues({ ...values, [f.key]: ev.target.value })
              setSaved(false)
            },
          }
          return (
            <div key={f.key} className="admin-field">
              <label htmlFor={id}>{f.label}</label>
              {f.kind === 'lines' ? <textarea {...common} rows={5} /> : <input {...common} type="text" />}
              {errors[f.key] && (
                <span id={`${id}-error`} className="field-error">
                  {errors[f.key]}
                </span>
              )}
            </div>
          )
        })}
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
