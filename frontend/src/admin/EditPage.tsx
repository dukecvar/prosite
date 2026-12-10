import { useCallback, useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { ApiError, fetchAdminContent, saveUserInfo, type AdminContent, type UserInfoUpdate } from '../api/client'
import LoadState from '../components/LoadState'
import NotFound from '../pages/NotFound'
import { useSession } from '../session/SessionContext'
import ProjectsEditor from './ProjectsEditor'
import ResumeEditor from './ResumeEditor'
import FieldsEditor, { type FieldDef } from './FieldsEditor'

type State =
  | { loading: true }
  | { loading: false; expired: true }
  | { loading: false; expired?: false; error: string }
  | { loading: false; expired?: false; error: null; content: AdminContent }

interface Section {
  title: string
  fields: FieldDef[]
  /** Builds the payload from the editor's string values. */
  toUpdate?: (values: Record<string, string>) => UserInfoUpdate
}

const text = (key: string, label: string): FieldDef => ({ key, label, kind: 'text' })

const SECTIONS: Record<string, Section> = {
  name: { title: 'Edit name', fields: [text('name', 'Name')] },
  location: { title: 'Edit location', fields: [text('location', 'Location')] },
  titles: {
    title: 'Edit titles',
    fields: [{ key: 'titles', label: 'Titles (one per line)', kind: 'lines' }],
    toUpdate: (v) => ({
      titles: v.titles
        .split('\n')
        .map((t) => t.trim())
        .filter(Boolean),
    }),
  },
  contact: {
    title: 'Edit contact',
    fields: [text('email', 'Email'), text('phone', 'Phone'), text('linkedinUrl', 'LinkedIn URL'), text('githubUrl', 'GitHub URL')],
  },
}

const RESUME_KEYS = { master: 'masterResumeMd', brief: 'briefResumeMd', full: 'fullResumeMd' } as const
type ResumeType = keyof typeof RESUME_KEYS
const isResume = (f: string): f is ResumeType => Object.hasOwn(RESUME_KEYS, f)
const CUSTOM = (f: string) => f === 'projects' || isResume(f)

function initialFor(section: Section, content: AdminContent): Record<string, string> {
  const raw = content as unknown as Record<string, unknown>
  const out: Record<string, string> = {}
  for (const f of section.fields) {
    const v = raw[f.key]
    out[f.key] = Array.isArray(v) ? v.join('\n') : typeof v === 'string' ? v : ''
  }
  return out
}

function Loaded({ field }: { field: string }) {
  const session = useSession()
  const [state, setState] = useState<State>({ loading: true })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let cancelled = false
    setState({ loading: true })
    fetchAdminContent().then(
      (content) => !cancelled && setState({ loading: false, error: null, content }),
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
  const section = SECTIONS[field]
  return (
    <LoadState loading={state.loading} error={'error' in state ? state.error : null} onRetry={retry}>
      {'content' in state &&
        (field === 'projects' ? (
          <ProjectsEditor
            key={field}
            initial={state.content.projects}
            onSave={(projects) => saveUserInfo({ projects })}
          />
        ) : isResume(field) ? (
          <ResumeEditor
            key={field}
            type={field}
            initial={state.content[RESUME_KEYS[field]] ?? ''}
            onSave={saveUserInfo}
          />
        ) : (
          <FieldsEditor
            key={field}
            title={section.title}
            fields={section.fields}
            initial={initialFor(section, state.content)}
            onSave={(values) => saveUserInfo(section.toUpdate ? section.toUpdate(values) : (values as UserInfoUpdate))}
          />
        ))}
    </LoadState>
  )
}

export default function EditPage() {
  const { field = '' } = useParams()
  if (!Object.hasOwn(SECTIONS, field) && !CUSTOM(field)) return <NotFound />
  // Keyed so switching between editors refetches the content.
  return <Loaded key={field} field={field} />
}
