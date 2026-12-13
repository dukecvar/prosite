import { vi } from 'vitest'
import {
  ApiError,
  deleteMessage,
  fetchResume,
  fetchUserInfo,
  logout,
  sendMessage,
  setMessageRead,
} from './client'

afterEach(() => vi.restoreAllMocks())

describe('api client', () => {
  it('fetchUserInfo returns parsed json', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{"name":"X"}', { status: 200 }))
    expect((await fetchUserInfo()).name).toBe('X')
    expect(fetch).toHaveBeenCalledWith('/api/userinfo', expect.anything())
  })

  it('fetchResume hits the typed endpoint', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{"type":"brief"}', { status: 200 }))
    await fetchResume('brief')
    expect(fetch).toHaveBeenCalledWith('/api/resumes/current/brief', expect.anything())
  })

  it('throws ApiError with parsed body on non-2xx', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('{"error":"not_found","message":"nope"}', { status: 404 }),
    )
    await expect(fetchUserInfo()).rejects.toMatchObject({ status: 404, code: 'not_found', message: 'nope' })
    await expect(fetchUserInfo()).rejects.toBeInstanceOf(ApiError)
  })

  it('throws ApiError even when the body is not json', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('<html>', { status: 502 }))
    await expect(fetchUserInfo()).rejects.toMatchObject({ status: 502, code: 'http_502' })
  })

  it('falls back to a default message when statusText is empty', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('<html>', { status: 503, statusText: '' }))
    await expect(fetchUserInfo()).rejects.toMatchObject({ status: 503, message: 'Request failed' })
  })

  it('throws ApiError when an error body is json null or a non-object', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('null', { status: 500 }))
    await expect(fetchUserInfo()).rejects.toMatchObject({ status: 500, code: 'http_500' })
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('"oops"', { status: 500 }))
    await expect(fetchUserInfo()).rejects.toBeInstanceOf(ApiError)
  })

  it('throws ApiError bad_response when a 2xx body is not json', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('<!doctype html>', { status: 200 }))
    await expect(fetchUserInfo()).rejects.toMatchObject({ status: 200, code: 'bad_response' })
  })

  it('puts validation fields on ApiError', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(
      async () =>
        new Response('{"error":"validation","message":"m","fields":{"name":"too long"}}', { status: 422 }),
    )
    await expect(sendMessage({ fromName: '', fromEmail: '', subject: '', body: '' })).rejects.toMatchObject({
      status: 422,
      fields: { name: 'too long' },
    })
    await expect(fetchUserInfo()).rejects.toMatchObject({ fields: { name: 'too long' } })
  })

  it('ApiError fields default to empty', () => {
    expect(new ApiError(500, 'x', 'y').fields).toEqual({})
  })

  it('sendMessage posts json to /api/messages', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 204 }))
    const input = { fromName: 'A', fromEmail: 'a@b.c', subject: 's', body: 'b' }
    await sendMessage(input)
    const [url, init] = spy.mock.calls[0]
    expect(url).toBe('/api/messages')
    expect(init?.method).toBe('POST')
    expect(new Headers(init?.headers).get('Content-Type')).toBe('application/json')
    expect(JSON.parse(init?.body as string)).toEqual(input)
  })

  it('deleteMessage uses DELETE', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 204 }))
    await deleteMessage(7)
    expect(spy.mock.calls[0][0]).toBe('/api/messages/7')
    expect(spy.mock.calls[0][1]?.method).toBe('DELETE')
  })

  it('setMessageRead posts {"read":true} and returns the message', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{"id":7,"read":true}', { status: 200 }))
    const m = await setMessageRead(7, true)
    expect(m.read).toBe(true)
    expect(spy.mock.calls[0][1]?.method).toBe('POST')
    expect(spy.mock.calls[0][1]?.body).toBe('{"read":true}')
  })

  it('logout posts to /api/auth/logout', async () => {
    const spy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 204 }))
    await logout()
    expect(spy.mock.calls[0][0]).toBe('/api/auth/logout')
    expect(spy.mock.calls[0][1]?.method).toBe('POST')
  })
})
