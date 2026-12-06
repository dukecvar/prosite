import type { components } from './schema'

type Schemas = components['schemas']
export type UserInfo = Schemas['dev.dukecvar.prosite.web.UserInfoDto']
export type Project = Schemas['dev.dukecvar.prosite.web.ProjectDto']
export type Resume = Schemas['dev.dukecvar.prosite.web.ResumeDto']
export type ErrorBody = Schemas['dev.dukecvar.prosite.web.ErrorDto']

export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

async function getJson<T>(path: string): Promise<T> {
  const res = await fetch(path, { headers: { Accept: 'application/json' } })
  if (!res.ok) {
    let body: Partial<ErrorBody> = {}
    try {
      body = await res.json()
    } catch {
      // non-JSON error body (e.g. a proxy error page)
    }
    throw new ApiError(
      res.status,
      body.error ?? `http_${res.status}`,
      body.message ?? res.statusText ?? 'Request failed',
    )
  }
  return (await res.json()) as T
}

export function fetchUserInfo(): Promise<UserInfo> {
  return getJson<UserInfo>('/api/userinfo')
}

export function fetchResume(type: 'brief' | 'full'): Promise<Resume> {
  return getJson<Resume>(`/api/resumes/current/${type}`)
}
