import { act, render, screen, waitFor } from '@testing-library/react'
import { StrictMode } from 'react'
import { afterEach, beforeEach, expect, it, vi, type Mock } from 'vitest'
import Captcha from './Captcha'

type TurnstileApi = NonNullable<Window['turnstile']>

let renderMock: Mock<TurnstileApi['render']>
let reset: Mock<TurnstileApi['reset']>
let remove: Mock<TurnstileApi['remove']>

beforeEach(() => {
  renderMock = vi.fn<TurnstileApi['render']>(() => 'w1')
  reset = vi.fn<TurnstileApi['reset']>()
  remove = vi.fn<TurnstileApi['remove']>()
  window.turnstile = { render: renderMock, reset, remove }
})

afterEach(() => {
  delete window.turnstile
  document.head.querySelectorAll('script[src*="challenges.cloudflare.com"]').forEach((s) => s.remove())
  vi.unstubAllGlobals()
})

const flush = async () => {
  await act(async () => {})
  await act(async () => {})
}

const options = () => renderMock.mock.calls[0][1]

it('renders nothing without a site key', async () => {
  const { container } = render(<Captcha siteKey={null} verified={false} onVerified={() => {}} />)
  await flush()
  expect(container).toBeEmptyDOMElement()
  expect(renderMock).not.toHaveBeenCalled()
})

it('renders the widget with the site key', async () => {
  render(<Captcha siteKey="site-1" verified={false} onVerified={() => {}} />)
  await waitFor(() => expect(renderMock).toHaveBeenCalledTimes(1))
  expect(options().sitekey).toBe('site-1')
})

it('verifies the token then calls onVerified', async () => {
  let resolveFetch: (r: Response) => void = () => {}
  const fetchMock = vi.fn().mockReturnValue(new Promise<Response>((r) => (resolveFetch = r)))
  vi.stubGlobal('fetch', fetchMock)
  const onVerified = vi.fn()
  render(<Captcha siteKey="site-1" verified={false} onVerified={onVerified} />)
  await waitFor(() => expect(renderMock).toHaveBeenCalled())
  options().callback('tok')
  await flush()
  expect(onVerified).not.toHaveBeenCalled()
  resolveFetch(new Response(null, { status: 204 }))
  await waitFor(() => expect(onVerified).toHaveBeenCalledTimes(1))
  expect(fetchMock).toHaveBeenCalledTimes(1)
  const [url, init] = fetchMock.mock.calls[0]
  expect(url).toBe('/api/captcha/verify')
  expect(init.method).toBe('POST')
  expect(init.body).toBe('{"token":"tok"}')
})

it('shows an alert and resets the widget when verification fails', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 403 })))
  const onVerified = vi.fn()
  render(<Captcha siteKey="site-1" verified={false} onVerified={onVerified} />)
  await waitFor(() => expect(renderMock).toHaveBeenCalled())
  options().callback('tok')
  expect(await screen.findByRole('alert')).toHaveTextContent('Verification failed. Please try again.')
  expect(onVerified).not.toHaveBeenCalled()
  expect(reset).toHaveBeenCalledWith('w1')
})

it('shows Verified and does not render the widget when verified', async () => {
  render(<Captcha siteKey="site-1" verified onVerified={() => {}} />)
  await flush()
  expect(screen.getByText('Verified')).toBeInTheDocument()
  expect(renderMock).not.toHaveBeenCalled()
})

it('removes the widget on unmount', async () => {
  const { unmount } = render(<Captcha siteKey="site-1" verified={false} onVerified={() => {}} />)
  await waitFor(() => expect(renderMock).toHaveBeenCalled())
  unmount()
  expect(remove).toHaveBeenCalledWith('w1')
})

it('leaves one live widget under StrictMode', async () => {
  render(
    <StrictMode>
      <Captcha siteKey="site-1" verified={false} onVerified={() => {}} />
    </StrictMode>,
  )
  await waitFor(() => expect(renderMock).toHaveBeenCalled())
  await Promise.resolve()
  expect(renderMock.mock.calls.length - remove.mock.calls.length).toBe(1)
})

it('waits for the script to load and adds a single script element', async () => {
  delete window.turnstile
  const { unmount } = render(<Captcha siteKey="site-1" verified={false} onVerified={() => {}} />)
  const scripts = document.head.querySelectorAll('script[src="https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit"]')
  expect(scripts).toHaveLength(1)
  expect(renderMock).not.toHaveBeenCalled()
  window.turnstile = { render: renderMock, reset, remove }
  scripts[0].dispatchEvent(new Event('load'))
  await waitFor(() => expect(renderMock).toHaveBeenCalledTimes(1))
  unmount()
  render(<Captcha siteKey="site-1" verified={false} onVerified={() => {}} />)
  expect(document.head.querySelectorAll('script[src*="challenges.cloudflare.com"]')).toHaveLength(1)
})

it('does not crash when the script fails to load', async () => {
  delete window.turnstile
  render(<Captcha siteKey="site-1" verified={false} onVerified={() => {}} />)
  document.head.querySelector('script[src*="challenges.cloudflare.com"]')!.dispatchEvent(new Event('error'))
  expect(await screen.findByRole('alert')).toBeInTheDocument()
  expect(renderMock).not.toHaveBeenCalled()
})

it('ignores a callback that fires after unmount', async () => {
  const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }))
  vi.stubGlobal('fetch', fetchMock)
  const errorSpy = vi.spyOn(console, 'error').mockImplementation(() => {})
  const onVerified = vi.fn()
  const { unmount } = render(<Captcha siteKey="site-1" verified={false} onVerified={onVerified} />)
  await waitFor(() => expect(renderMock).toHaveBeenCalled())
  const { callback } = options()
  unmount()
  callback('tok')
  await flush()
  expect(fetchMock).not.toHaveBeenCalled()
  expect(onVerified).not.toHaveBeenCalled()
  expect(errorSpy).not.toHaveBeenCalled()
  errorSpy.mockRestore()
})
