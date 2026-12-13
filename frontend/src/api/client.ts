import type { components } from './schema'

type Schemas = components['schemas']
export type UserInfo = Schemas['dev.dukecvar.prosite.web.UserInfoDto']
export type Project = Schemas['dev.dukecvar.prosite.web.ProjectDto']
export type Resume = Schemas['dev.dukecvar.prosite.web.ResumeDto']
export type ErrorBody = Schemas['dev.dukecvar.prosite.web.ErrorDto']
export type Me = Schemas['dev.dukecvar.prosite.web.MeDto']
export type AdminContent = Schemas['dev.dukecvar.prosite.web.AdminContentDto']
export type UserInfoUpdate = Schemas['dev.dukecvar.prosite.web.UserInfoUpdateDto']
export type Message = Schemas['dev.dukecvar.prosite.web.MessageDto']
export type MessageList = Schemas['dev.dukecvar.prosite.web.MessagesDto']
export type MessageInput = Schemas['dev.dukecvar.prosite.web.MessageInputDto']

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>

  constructor(status: number, code: string, message: string, fields: Record<string, string> = {}) {
    super(message)
    this.fields = fields
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

async function failure(res: Response): Promise<ApiError> {
  let body: Partial<ErrorBody> & { fields?: unknown } = {}
  try {
    const parsed: unknown = await res.json()
    if (parsed !== null && typeof parsed === 'object') body = parsed as typeof body
  } catch {
    // non-JSON error body (e.g. a proxy error page)
  }
  const fields: Record<string, string> = {}
  if (body.fields !== null && typeof body.fields === 'object') {
    for (const [k, v] of Object.entries(body.fields)) if (typeof v === 'string') fields[k] = v
  }
  return new ApiError(
    res.status,
    typeof body.error === 'string' ? body.error : `http_${res.status}`,
    typeof body.message === 'string' ? body.message : res.statusText || 'Request failed',
    fields,
  )
}

async function request(path: string, init: RequestInit): Promise<Response> {
  const res = await fetch(path, init)
  if (!res.ok) throw await failure(res)
  return res
}

async function parseJson<T>(res: Response): Promise<T> {
  try {
    return (await res.json()) as T
  } catch {
    // e.g. the SPA index.html returned for a wrong path
    throw new ApiError(res.status, 'bad_response', 'Response was not valid JSON')
  }
}

async function getJson<T>(path: string): Promise<T> {
  return parseJson<T>(await request(path, { headers: { Accept: 'application/json' } }))
}

function send(method: string, path: string, body?: unknown): Promise<Response> {
  return request(path, {
    method,
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  })
}

export function fetchUserInfo(): Promise<UserInfo> {
  return getJson<UserInfo>('/api/userinfo')
}

export function fetchResume(type: 'brief' | 'full'): Promise<Resume> {
  return getJson<Resume>(`/api/resumes/current/${type}`)
}

export function fetchMe(): Promise<Me> {
  return getJson<Me>('/api/auth/me')
}

export async function verifyCaptcha(token: string): Promise<void> {
  await send('POST', '/api/captcha/verify', { token })
}

export async function logout(): Promise<void> {
  await send('POST', '/api/auth/logout')
}

export async function sendMessage(input: MessageInput): Promise<void> {
  await send('POST', '/api/messages', input)
}

export function fetchAdminContent(): Promise<AdminContent> {
  return getJson<AdminContent>('/api/admin/content')
}

export async function saveUserInfo(update: UserInfoUpdate): Promise<void> {
  await send('POST', '/api/userinfo', update)
}

export function fetchMessages(): Promise<MessageList> {
  return getJson<MessageList>('/api/messages')
}

export function fetchMessage(id: number): Promise<Message> {
  return getJson<Message>(`/api/messages/${id}`)
}

export async function setMessageRead(id: number, read: boolean): Promise<Message> {
  return parseJson<Message>(await send('POST', `/api/messages/${id}`, { read }))
}

export async function deleteMessage(id: number): Promise<void> {
  await send('DELETE', `/api/messages/${id}`)
}
