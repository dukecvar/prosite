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
      const parsed: unknown = await res.json()
      if (parsed !== null && typeof parsed === 'object') body = parsed as Partial<ErrorBody>
    } catch {
      // non-JSON error body (e.g. a proxy error page)
    }
    throw new ApiError(
      res.status,
      typeof body.error === 'string' ? body.error : `http_${res.status}`,
      typeof body.message === 'string' ? body.message : res.statusText || 'Request failed',
    )
  }
  try {
    return (await res.json()) as T
  } catch {
    // e.g. the SPA index.html returned for a wrong path
    throw new ApiError(res.status, 'bad_response', 'Response was not valid JSON')
  }
}

export function fetchUserInfo(): Promise<UserInfo> {
  return getJson<UserInfo>('/api/userinfo')
}

export function fetchResume(type: 'brief' | 'full'): Promise<Resume> {
  return getJson<Resume>(`/api/resumes/current/${type}`)
}
