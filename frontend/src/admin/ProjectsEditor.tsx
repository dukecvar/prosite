import { useRef, useState } from 'react'
import { ApiError, type Project } from '../api/client'
import { useSession } from '../session/SessionContext'
import './admin.css'

const MAX_PROJECTS = 50
const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/

interface Draft {
  key: number
  slug: string
  name: string
  url: string
  description: string
}

interface Props {
  initial: Project[]
  onSave: (projects: Project[]) => Promise<void>
}

type DraftErrors = Partial<Record<'slug' | 'name' | 'url' | 'description', string>>

function validate(drafts: Draft[]): DraftErrors[] {
  const counts = new Map<string, number>()
  for (const d of drafts) counts.set(d.slug, (counts.get(d.slug) ?? 0) + 1)
  return drafts.map((d) => {
    const e: DraftErrors = {}
    if (!SLUG.test(d.slug)) e.slug = 'Slug must be lowercase letters and digits separated by single hyphens.'
    else if ((counts.get(d.slug) ?? 0) > 1) e.slug = 'Slug must be unique.'
    if (d.name.trim().length < 1 || d.name.length > 200) e.name = 'Name is required (up to 200 characters).'
    const url = d.url.trim()
    if (url && !/^https?:\/\/\S+$/i.test(url)) e.url = 'URL must start with http:// or https://.'
    if (d.description.length > 5000) e.description = 'Description must be at most 5000 characters.'
    return e
  })
}

export default function ProjectsEditor({ initial, onSave }: Props) {
  const session = useSession()
  const nextKey = useRef(initial.length)
  const [drafts, setDrafts] = useState<Draft[]>(() =>
    initial.map((p, i) => ({ key: i, slug: p.slug, name: p.name, url: p.url ?? '', description: p.description })),
  )
  const [showErrors, setShowErrors] = useState(false)
  const [serverErrors, setServerErrors] = useState<string[]>([])
  const [formError, setFormError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)

  const errors = validate(drafts)

  function change(next: Draft[]) {
    setDrafts(next)
    setSaved(false)
  }
  function update(index: number, patch: Partial<Draft>) {
    change(drafts.map((d, i) => (i === index ? { ...d, ...patch } : d)))
  }
  function move(index: number, delta: number) {
    const target = index + delta
    if (target < 0 || target >= drafts.length) return
    const next = [...drafts]
    ;[next[index], next[target]] = [next[target], next[index]]
    change(next)
  }
  function add() {
    change([...drafts, { key: nextKey.current++, slug: '', name: '', url: '', description: '' }])
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (saving) return
    setSaved(false)
    setServerErrors([])
    setFormError(null)
    if (errors.some((er) => Object.keys(er).length > 0)) {
      setShowErrors(true)
      setFormError('Please fix the highlighted problems and try again.')
      return
    }
    setShowErrors(false)
    setSaving(true)
    try {
      await onSave(
        drafts.map((d) => ({ slug: d.slug, name: d.name, url: d.url.trim() === '' ? null : d.url.trim(), description: d.description })),
      )
      setSaved(true)
      await session.refreshInfo()
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        setFormError('Your session has expired. Please log in again.')
        void session.refreshMe().catch(() => {})
      } else if (err instanceof ApiError && err.status === 422 && Object.keys(err.fields).length > 0) {
        setServerErrors(Object.values(err.fields))
      } else {
        setFormError('Your changes could not be saved. Please try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  return (
    <main className="admin-edit">
      <h1>Edit projects</h1>
      <form onSubmit={submit} noValidate>
        {drafts.map((d, i) => {
          const er = showErrors ? errors[i] : {}
          const field = (name: 'slug' | 'name' | 'url' | 'description', label: string, multiline = false) => {
            const id = `project-${d.key}-${name}`
            const props = {
              id,
              value: d[name],
              'aria-invalid': er[name] ? true : undefined,
              'aria-describedby': er[name] ? `${id}-error` : undefined,
              onChange: (ev: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => update(i, { [name]: ev.target.value }),
            }
            return (
              <div className="admin-field">
                <label htmlFor={id}>{label}</label>
                {multiline ? <textarea {...props} rows={4} /> : <input {...props} type="text" />}
                {er[name] && (
                  <span id={`${id}-error`} className="field-error">
                    {er[name]}
                  </span>
                )}
              </div>
            )
          }
          return (
            <fieldset key={d.key} className="admin-project">
              <legend>{`Project ${i + 1}`}</legend>
              {field('slug', 'Slug')}
              {field('name', 'Name')}
              {field('url', 'URL (optional)')}
              {field('description', 'Description', true)}
              <div className="admin-actions">
                <button type="button" onClick={() => move(i, -1)} disabled={i === 0}>
                  Move up
                </button>
                <button type="button" onClick={() => move(i, 1)} disabled={i === drafts.length - 1}>
                  Move down
                </button>
                <button type="button" onClick={() => change(drafts.filter((_, j) => j !== i))}>
                  Remove
                </button>
              </div>
            </fieldset>
          )
        })}
        <div className="admin-actions">
          <button type="button" onClick={add} disabled={drafts.length >= MAX_PROJECTS}>
            Add project
          </button>
          {drafts.length >= MAX_PROJECTS && <span>Maximum of {MAX_PROJECTS} projects.</span>}
        </div>
        {(serverErrors.length > 0 || formError) && (
          <div role="alert">
            {formError && <p>{formError}</p>}
            {serverErrors.map((m, i) => (
              <p key={i}>{m}</p>
            ))}
          </div>
        )}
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
