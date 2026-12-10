import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import MessageMe from './MessageMe'
import { renderPage, info, loggedOutSession } from './testUtils'

const verified = { ...info, contact: { email: 'a@example.com', phone: '+1 555 0100' } }
const fetchMock = vi.fn()

beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
})
afterEach(() => vi.unstubAllGlobals())

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function renderVerified() {
  return renderPage(<MessageMe />, '/contact/message', '/contact/message', undefined, verified)
}

async function fill(user: ReturnType<typeof userEvent.setup>, email = 'me@example.com') {
  await user.type(screen.getByLabelText('Your name'), 'Me')
  await user.type(screen.getByLabelText('Your email'), email)
  await user.type(screen.getByLabelText('Subject'), 'Hi')
  await user.type(screen.getByLabelText('Message'), 'Hello there')
}

it('is disabled with a Verify to send hint when unverified', () => {
  renderPage(<MessageMe />, '/contact/message')
  for (const l of ['Your name', 'Your email', 'Subject', 'Message']) expect(screen.getByLabelText(l)).toBeDisabled()
  expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled()
  expect(screen.getByText('Verify to send')).toBeInTheDocument()
  expect(fetchMock).not.toHaveBeenCalled()
})

it('is enabled when the session is logged in', () => {
  const session = { ...loggedOutSession, me: { loggedIn: true, loginEnabled: true } } as typeof loggedOutSession
  renderPage(<MessageMe />, '/contact/message', '/contact/message', session)
  expect(screen.getByLabelText('Subject')).toBeEnabled()
  expect(screen.queryByText('Verify to send')).not.toBeInTheDocument()
})

it('shows required errors for an empty form and does not send', async () => {
  const user = userEvent.setup()
  renderVerified()
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(screen.getAllByText(/is required/)).toHaveLength(4)
  expect(screen.getByLabelText('Your name')).toHaveFocus()
  expect(fetchMock).not.toHaveBeenCalled()
})

it('rejects a malformed email', async () => {
  const user = userEvent.setup()
  renderVerified()
  await fill(user, 'a@b')
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(screen.getByText('Enter a valid email address')).toBeInTheDocument()
  expect(fetchMock).not.toHaveBeenCalled()
})

it('rejects over-long fields', async () => {
  const user = userEvent.setup()
  renderVerified()
  await fill(user)
  await user.type(screen.getByLabelText('Subject'), 'x'.repeat(200))
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(screen.getByText('Subject must be at most 200 characters')).toBeInTheDocument()
  expect(fetchMock).not.toHaveBeenCalled()
})

it('posts the exact payload and shows success, clearing the form', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValue(json(201, {}))
  renderVerified()
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(await screen.findByText('Your message has been sent')).toBeInTheDocument()
  const [url, init] = fetchMock.mock.calls[0]
  expect(url).toBe('/api/messages')
  expect(init.method).toBe('POST')
  expect(JSON.parse(init.body)).toEqual({ fromName: 'Me', fromEmail: 'me@example.com', subject: 'Hi', body: 'Hello there' })
  expect(screen.queryByLabelText('Subject')).not.toBeInTheDocument()
})

it('shows 422 field errors inline and keeps the input', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValue(json(422, { error: 'validation', message: 'bad', fields: { subject: 'Subject is too spicy' } }))
  renderVerified()
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(await screen.findByText('Subject is too spicy')).toBeInTheDocument()
  expect(screen.getByLabelText('Subject')).toHaveValue('Hi')
})

it('shows a rate limit message on 429', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValue(json(429, { error: 'rate_limited', message: 'slow' }))
  renderVerified()
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('You have sent several messages recently. Please try again later.')
  expect(screen.getByLabelText('Message')).toHaveValue('Hello there')
})

it('prompts re-verification on 403 captcha_required', async () => {
  const user = userEvent.setup()
  fetchMock.mockResolvedValue(json(403, { error: 'captcha_required', message: 'verify' }))
  renderVerified()
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(await screen.findByRole('alert')).toHaveTextContent(/verify again/i)
})

it('shows an alert on network failure and keeps the form', async () => {
  const user = userEvent.setup()
  fetchMock.mockRejectedValue(new TypeError('network'))
  renderVerified()
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Send' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong')
  expect(screen.getByLabelText('Your name')).toHaveValue('Me')
})

it('disables the button while sending so a second click does not resend', async () => {
  const user = userEvent.setup()
  let resolve!: (r: Response) => void
  fetchMock.mockReturnValue(new Promise<Response>((r) => (resolve = r)))
  renderVerified()
  await fill(user)
  const button = screen.getByRole('button', { name: /Send/ })
  await user.click(button)
  await waitFor(() => expect(button).toBeDisabled())
  await user.click(button)
  expect(fetchMock).toHaveBeenCalledTimes(1)
  resolve(json(201, {}))
  expect(await screen.findByText('Your message has been sent')).toBeInTheDocument()
})
