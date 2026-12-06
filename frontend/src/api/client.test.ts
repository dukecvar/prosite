import { vi } from 'vitest'
import { ApiError, fetchResume, fetchUserInfo } from './client'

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
})
